-- Run with psql connected as a PostgreSQL administrator to the postgres database.
-- The role is created only once; local credentials remain stable across restarts.
SELECT pg_advisory_lock(71018);

DO $$
BEGIN
    IF EXISTS (
        SELECT 1 FROM pg_database
        WHERE datname = 'users' AND pg_get_userbyid(datdba) <> 'user_service'
    ) THEN
        RAISE EXCEPTION USING ERRCODE = '42501',
            MESSAGE = 'existing users database is not owned by user_service; refusing to change its owner or ACLs';
    END IF;
END
$$;

SELECT format('CREATE ROLE user_service LOGIN PASSWORD %L NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS', :'user_password')
WHERE NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'user_service')
\gexec

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_roles
        WHERE rolname = 'user_service'
          AND rolcanlogin
          AND NOT rolsuper
          AND NOT rolcreatedb
          AND NOT rolcreaterole
          AND NOT rolreplication
          AND NOT rolbypassrls
    ) THEN
        RAISE EXCEPTION USING ERRCODE = '42501',
            MESSAGE = 'user_service must have LOGIN and no administrative privileges';
    END IF;

    IF EXISTS (SELECT 1 FROM pg_auth_members WHERE member = 'user_service'::regrole) THEN
        RAISE EXCEPTION USING ERRCODE = '42501',
            MESSAGE = 'user_service must not be a member of other roles';
    END IF;
END
$$;

SELECT 'CREATE DATABASE users OWNER user_service'
WHERE NOT EXISTS (SELECT 1 FROM pg_database WHERE datname = 'users')
\gexec

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_database
        WHERE datname = 'users' AND pg_get_userbyid(datdba) = 'user_service'
    ) THEN
        RAISE EXCEPTION USING ERRCODE = '42501',
            MESSAGE = 'users database owner is not user_service; refusing to change ACLs';
    END IF;
END
$$;

\connect users
BEGIN;
SELECT pg_advisory_xact_lock(71018);
REVOKE CONNECT ON DATABASE users FROM PUBLIC;
GRANT CONNECT ON DATABASE users TO user_service;
REVOKE ALL ON SCHEMA public FROM PUBLIC;
GRANT USAGE, CREATE ON SCHEMA public TO user_service;
COMMIT;
SELECT current_database() AS database, current_user AS connected_role;
