-- ============================================================
-- Dovaryn database role and schema bootstrap
-- ============================================================
-- Provision the runtime and migration roles for the currently
-- connected application database.
--
-- Run as a PostgreSQL administrator after creating the
-- application database.
--
-- Automated tests should use their dedicated test database
-- role and test setup.
--
-- For existing installations, legacy roles are renamed in place:
--   banking_app      -> dovaryn_api
--   banking_migrator -> dovaryn_migrator
--
-- Renaming preserves role ownership and grants because PostgreSQL
-- retains the role identity. If both names of a pair already exist,
-- this script aborts instead of attempting to merge permissions.
--
-- Passwords are intentionally not stored in this script.

DO
$$
    BEGIN
        -- Runtime role: migrate the legacy name or create the new role.
        IF EXISTS (SELECT 1
                   FROM pg_roles
                   WHERE rolname = 'banking_app') THEN
            IF EXISTS (SELECT 1
                       FROM pg_roles
                       WHERE rolname = 'dovaryn_api') THEN
                RAISE EXCEPTION
                    'Both banking_app and dovaryn_api roles exist. Resolve the role conflict manually before running this script.';
            END IF;

            ALTER ROLE banking_app RENAME TO dovaryn_api;
        ELSIF NOT EXISTS (SELECT 1
                          FROM pg_roles
                          WHERE rolname = 'dovaryn_api') THEN
            CREATE ROLE dovaryn_api LOGIN;
        END IF;

        -- Migration role: migrate the legacy name or create the new role.
        IF EXISTS (SELECT 1
                   FROM pg_roles
                   WHERE rolname = 'banking_migrator') THEN
            IF EXISTS (SELECT 1
                       FROM pg_roles
                       WHERE rolname = 'dovaryn_migrator') THEN
                RAISE EXCEPTION
                    'Both banking_migrator and dovaryn_migrator roles exist. Resolve the role conflict manually before running this script.';
            END IF;

            ALTER ROLE banking_migrator RENAME TO dovaryn_migrator;
        ELSIF NOT EXISTS (SELECT 1
                          FROM pg_roles
                          WHERE rolname = 'dovaryn_migrator') THEN
            CREATE ROLE dovaryn_migrator LOGIN;
        END IF;
    END
$$;

-- ============================================================
-- Role security attributes
-- ============================================================

-- Neither account may administer the cluster or bypass RLS.
ALTER ROLE dovaryn_api
    WITH LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS;

ALTER ROLE dovaryn_migrator
    WITH LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS;

-- ============================================================
-- Database connection privileges
-- ============================================================

-- Grant connection privileges for the currently connected database.
DO
$$
    BEGIN
        EXECUTE format(
                'GRANT CONNECT ON DATABASE %I TO dovaryn_api, dovaryn_migrator',
                current_database()
                );
    END
$$;

-- ============================================================
-- Dedicated application schema
-- ============================================================

CREATE SCHEMA IF NOT EXISTS dovaryn_core
    AUTHORIZATION dovaryn_migrator;

ALTER SCHEMA dovaryn_core
    OWNER TO dovaryn_migrator;

-- Remove any schema privileges inherited through PUBLIC.
REVOKE ALL ON SCHEMA dovaryn_core
    FROM PUBLIC;

-- Runtime can resolve application objects but cannot create schema objects.
GRANT USAGE ON SCHEMA dovaryn_core
    TO dovaryn_api;

REVOKE CREATE ON SCHEMA dovaryn_core
    FROM dovaryn_api;

-- Flyway requires permission to create and alter application objects.
GRANT USAGE, CREATE ON SCHEMA dovaryn_core
    TO dovaryn_migrator;


-- ============================================================
-- Restricted administrative privilege helper
-- ============================================================

BEGIN;

-- This schema contains narrowly scoped administrative functions.
-- Its owner is the administrator executing this bootstrap script.
CREATE SCHEMA IF NOT EXISTS dovaryn_admin
    AUTHORIZATION CURRENT_USER;

ALTER SCHEMA dovaryn_admin
    OWNER TO CURRENT_USER;

-- The migration role may access the schema but cannot create objects.
-- The runtime role and PUBLIC receive no access.
REVOKE ALL ON SCHEMA dovaryn_admin
    FROM PUBLIC, dovaryn_api, dovaryn_migrator;

GRANT USAGE ON SCHEMA dovaryn_admin
    TO dovaryn_migrator;

-- This function closes the migrator's temporary access to public.
-- It must be owned by an administrator with sufficient authority
-- to revoke CREATE on schema public.
CREATE OR REPLACE FUNCTION dovaryn_admin.revoke_migrator_create_on_public()
    RETURNS VOID
    LANGUAGE plpgsql
    SECURITY DEFINER
    SET search_path = pg_catalog, pg_temp
AS
$$
BEGIN
    -- Only the migration login may request this operation.
    IF session_user <> 'dovaryn_migrator' THEN
        RAISE EXCEPTION
            'This function can only be invoked by dovaryn_migrator.';
    END IF;

    -- Do not close legacy schema access before V35.
    IF to_regclass('dovaryn_core.flyway_schema_history') IS NULL THEN
        RAISE EXCEPTION
            'Flyway history was not found in dovaryn_core.';
    END IF;

    IF NOT EXISTS (SELECT 1
                   FROM dovaryn_core.flyway_schema_history
                   WHERE version = '35'
                     AND success) THEN
        RAISE EXCEPTION
            'Cannot finalize legacy schema access before V35.';
    END IF;

    -- Execute with the privileges of the function owner.
    REVOKE CREATE ON SCHEMA public
        FROM dovaryn_migrator;

    -- Fail if any effective CREATE privilege remains.
    IF pg_catalog.has_schema_privilege(
            'dovaryn_migrator',
            'public',
            'CREATE'
       ) THEN
        RAISE EXCEPTION
            'dovaryn_migrator still has CREATE on public.';
    END IF;
END;
$$;

-- Explicitly ensure that the function belongs to the administrator.
    ALTER FUNCTION dovaryn_admin.revoke_migrator_create_on_public()
    OWNER TO CURRENT_USER;

-- Functions grant EXECUTE to PUBLIC by default.
-- Restrict execution to the migration role.
REVOKE ALL PRIVILEGES
    ON FUNCTION dovaryn_admin.revoke_migrator_create_on_public()
    FROM PUBLIC, dovaryn_api, dovaryn_migrator;

GRANT EXECUTE
    ON FUNCTION dovaryn_admin.revoke_migrator_create_on_public()
    TO dovaryn_migrator;

COMMIT;

-- ============================================================
-- Legacy schema access during migration transition
-- ============================================================

-- Historical migrations V1-V34 still create or reference objects in public.
-- The migrator needs temporary CREATE access until V35 has been
-- successfully applied.
--
-- After V35, the afterMigrate callback automatically revokes
-- the migrator's temporary CREATE privilege on public.
-- Rerunning this script remains safe and enforces the final
-- privilege state when executed by a database administrator.

DO
$$
    DECLARE
        migration_completed BOOLEAN := FALSE;
    BEGIN
        IF to_regclass('dovaryn_core.flyway_schema_history') IS NOT NULL THEN
            EXECUTE
                'SELECT EXISTS (
                    SELECT 1
                    FROM dovaryn_core.flyway_schema_history
                    WHERE version = ''35''
                      AND success
                )'
                INTO migration_completed;
        END IF;

        -- Neither the runtime role nor PUBLIC may create objects in public.
        REVOKE CREATE ON SCHEMA public
            FROM dovaryn_api, PUBLIC;

        IF migration_completed THEN
            -- V35 is complete: close the migrator's legacy schema access.
            REVOKE CREATE ON SCHEMA public
                FROM dovaryn_migrator;
        ELSE
            -- V1-V34 may still need to create or modify legacy objects.
            GRANT USAGE, CREATE ON SCHEMA public
                TO dovaryn_migrator;
        END IF;

        -- Verify that the migration role is closed out of public after V35.
        IF migration_completed
            AND has_schema_privilege(
                   'dovaryn_migrator',
                   'public',
                   'CREATE'
                ) THEN
            RAISE EXCEPTION
                'dovaryn_migrator still has CREATE privilege on public after V35.';
        END IF;
    END
$$;
