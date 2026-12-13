-- Run with psql connected as a PostgreSQL administrator to the postgres database.
-- The role is created only once; local credentials remain stable across restarts.
SELECT pg_advisory_lock(71019);

DO $$
BEGIN
    IF EXISTS (
        SELECT 1 FROM pg_database
        WHERE datname = 'analytics' AND pg_get_userbyid(datdba) <> 'analytics_service'
    ) THEN
        RAISE EXCEPTION USING ERRCODE = '42501',
            MESSAGE = 'existing analytics database is not owned by analytics_service; refusing to change its owner or ACLs';
    END IF;
END
$$;

SELECT format('CREATE ROLE analytics_service LOGIN PASSWORD %L NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS', :'analytics_password')
WHERE NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'analytics_service')
\gexec

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_roles
        WHERE rolname = 'analytics_service'
          AND rolcanlogin
          AND NOT rolsuper
          AND NOT rolcreatedb
          AND NOT rolcreaterole
          AND NOT rolreplication
          AND NOT rolbypassrls
    ) THEN
        RAISE EXCEPTION USING ERRCODE = '42501',
            MESSAGE = 'analytics_service must have LOGIN and no administrative privileges';
    END IF;

    IF EXISTS (SELECT 1 FROM pg_auth_members WHERE member = 'analytics_service'::regrole) THEN
        RAISE EXCEPTION USING ERRCODE = '42501',
            MESSAGE = 'analytics_service must not be a member of other roles';
    END IF;
END
$$;

SELECT 'CREATE DATABASE analytics OWNER analytics_service'
WHERE NOT EXISTS (SELECT 1 FROM pg_database WHERE datname = 'analytics')
\gexec

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_database
        WHERE datname = 'analytics' AND pg_get_userbyid(datdba) = 'analytics_service'
    ) THEN
        RAISE EXCEPTION USING ERRCODE = '42501',
            MESSAGE = 'analytics database owner is not analytics_service; refusing to change ACLs';
    END IF;
END
$$;

\connect analytics
BEGIN;
SELECT pg_advisory_xact_lock(71019);
REVOKE CONNECT ON DATABASE analytics FROM PUBLIC;
GRANT CONNECT ON DATABASE analytics TO analytics_service;
REVOKE ALL ON SCHEMA public FROM PUBLIC;
GRANT USAGE, CREATE ON SCHEMA public TO analytics_service;
COMMIT;
SELECT current_database() AS database, current_user AS connected_role;
