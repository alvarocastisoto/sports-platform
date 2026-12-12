-- Run with psql connected as a PostgreSQL administrator to the postgres database.
-- An existing role password and database ownership are never changed.
SELECT pg_advisory_lock(71017);

DO $$
BEGIN
    IF EXISTS (
        SELECT 1 FROM pg_database
        WHERE datname = 'training' AND pg_get_userbyid(datdba) <> 'training_service'
    ) THEN
        RAISE EXCEPTION USING ERRCODE = '42501',
            MESSAGE = 'existing training database is not owned by training_service; refusing to change its owner or ACLs';
    END IF;
END
$$;

SELECT 'CREATE ROLE training_service LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS'
WHERE NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'training_service')
\gexec

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_roles
        WHERE rolname = 'training_service'
          AND rolcanlogin
          AND NOT rolsuper
          AND NOT rolcreatedb
          AND NOT rolcreaterole
          AND NOT rolreplication
          AND NOT rolbypassrls
    ) THEN
        RAISE EXCEPTION USING ERRCODE = '42501',
            MESSAGE = 'training_service must have LOGIN and must not have SUPERUSER, CREATEDB, CREATEROLE, REPLICATION, or BYPASSRLS';
    END IF;

    IF EXISTS (
        SELECT 1 FROM pg_auth_members
        WHERE member = 'training_service'::regrole
    ) THEN
        RAISE EXCEPTION USING ERRCODE = '42501',
            MESSAGE = 'training_service must not be a member of other roles';
    END IF;
END
$$;

SELECT 'CREATE DATABASE training OWNER training_service'
WHERE NOT EXISTS (SELECT 1 FROM pg_database WHERE datname = 'training')
\gexec

-- Verify before changing any database ACLs. This also covers a newly created database.
DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_database
        WHERE datname = 'training' AND pg_get_userbyid(datdba) = 'training_service'
    ) THEN
        RAISE EXCEPTION USING ERRCODE = '42501',
            MESSAGE = 'training database owner is not training_service; refusing to change ACLs';
    END IF;
END
$$;

\connect training
BEGIN;
-- Reconnecting releases the session lock held in postgres.
SELECT pg_advisory_xact_lock(71017);
REVOKE CONNECT ON DATABASE training FROM PUBLIC;
GRANT CONNECT ON DATABASE training TO training_service;

DO $$
BEGIN
    IF EXISTS (
        SELECT 1
        FROM pg_database d,
             LATERAL aclexplode(COALESCE(d.datacl, acldefault('d', d.datdba))) a
        WHERE d.datname = 'training'
          AND a.grantee = 0
          AND a.privilege_type = 'CONNECT'
    ) THEN
        RAISE EXCEPTION USING ERRCODE = '42501',
            MESSAGE = 'PUBLIC still has CONNECT on training';
    END IF;

    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'keycloak')
       AND has_database_privilege('keycloak', 'training', 'CONNECT') THEN
        RAISE EXCEPTION USING ERRCODE = '42501',
            MESSAGE = 'keycloak has CONNECT on training';
    END IF;
END
$$;

REVOKE ALL ON SCHEMA public FROM PUBLIC;
GRANT USAGE, CREATE ON SCHEMA public TO training_service;
COMMIT;
SELECT current_database() AS database, current_user AS connected_role;
