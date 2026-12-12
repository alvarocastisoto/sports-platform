CREATE ROLE integration_service_test LOGIN PASSWORD 'integration-test-password' NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS;
CREATE DATABASE integration_test OWNER integration_service_test;
REVOKE CONNECT ON DATABASE integration_test FROM PUBLIC;
GRANT CONNECT ON DATABASE integration_test TO integration_service_test;
