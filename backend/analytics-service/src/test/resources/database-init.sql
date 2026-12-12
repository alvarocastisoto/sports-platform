CREATE ROLE analytics_service_test LOGIN PASSWORD 'analytics-test-password' NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS;
CREATE DATABASE analytics_test OWNER analytics_service_test;
REVOKE CONNECT ON DATABASE analytics_test FROM PUBLIC;
GRANT CONNECT ON DATABASE analytics_test TO analytics_service_test;
