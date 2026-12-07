-- Provision the runtime and migration roles for the currently connected
-- application database.
--
-- Run as a PostgreSQL administrator after creating the application database.
-- Automated tests should use their dedicated test database role and test setup.
--
-- For existing installations, legacy roles are renamed in place:
--   banking_app      -> dovaryn_api
--   banking_migrator -> dovaryn_migrator
--
-- Renaming preserves role ownership and grants because PostgreSQL retains
-- the role identity. If both names of a pair already exist, this script
-- aborts instead of attempting to merge their permissions.
--
-- Passwords are intentionally not stored in this script.

DO
$$
    BEGIN
        -- Runtime role: migrate the legacy name or create the new role.
        IF EXISTS (
            SELECT 1
            FROM pg_roles
            WHERE rolname = 'banking_app'
        ) THEN
            IF EXISTS (
                SELECT 1
                FROM pg_roles
                WHERE rolname = 'dovaryn_api'
            ) THEN
                RAISE EXCEPTION
                    'Both banking_app and dovaryn_api roles exist. Resolve the role conflict manually before running this script.';
            END IF;

            ALTER ROLE banking_app RENAME TO dovaryn_api;
        ELSIF NOT EXISTS (
            SELECT 1
            FROM pg_roles
            WHERE rolname = 'dovaryn_api'
        ) THEN
            CREATE ROLE dovaryn_api LOGIN;
        END IF;

        -- Migration role: migrate the legacy name or create the new role.
        IF EXISTS (
            SELECT 1
            FROM pg_roles
            WHERE rolname = 'banking_migrator'
        ) THEN
            IF EXISTS (
                SELECT 1
                FROM pg_roles
                WHERE rolname = 'dovaryn_migrator'
            ) THEN
                RAISE EXCEPTION
                    'Both banking_migrator and dovaryn_migrator roles exist. Resolve the role conflict manually before running this script.';
            END IF;

            ALTER ROLE banking_migrator RENAME TO dovaryn_migrator;
        ELSIF NOT EXISTS (
            SELECT 1
            FROM pg_roles
            WHERE rolname = 'dovaryn_migrator'
        ) THEN
            CREATE ROLE dovaryn_migrator LOGIN;
        END IF;
    END
$$;

-- Enforce that neither account is a superuser or can administer the cluster.
ALTER ROLE dovaryn_api
    WITH LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS;

ALTER ROLE dovaryn_migrator
    WITH LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS;

-- Grant database connection privileges for the currently connected database.
DO
$$
    BEGIN
        EXECUTE format(
                'GRANT CONNECT ON DATABASE %I TO dovaryn_api, dovaryn_migrator',
                current_database()
                );
    END
$$;

-- Runtime can use objects but cannot create or replace schema objects.
GRANT USAGE ON SCHEMA public TO dovaryn_api;
REVOKE CREATE ON SCHEMA public FROM dovaryn_api;
REVOKE CREATE ON SCHEMA public FROM PUBLIC;

-- Flyway needs schema access to create and alter its database objects.
GRANT USAGE, CREATE ON SCHEMA public TO dovaryn_migrator;
