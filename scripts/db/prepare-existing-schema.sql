-- ============================================================
-- Prepare an existing database for the Dovaryn schema
-- ============================================================
-- Run as a database administrator after bootstrap-roles.sql and
-- transfer-existing-ownership.sql, and before deploying the version
-- that contains V35.
--
-- This script moves only Flyway's history table. V35 moves the
-- application tables, sequences, and functions.

BEGIN;

DO
$$
    DECLARE
        history_exists_in_public BOOLEAN;
        history_exists_in_target BOOLEAN;
        expected_baseline_exists BOOLEAN;
    BEGIN
        IF NOT EXISTS (SELECT 1
                       FROM pg_roles
                       WHERE rolname = 'dovaryn_migrator') THEN
            RAISE EXCEPTION
                'dovaryn_migrator does not exist. Run bootstrap-roles.sql first.';
        END IF;

        CREATE SCHEMA IF NOT EXISTS dovaryn_core
            AUTHORIZATION dovaryn_migrator;

        ALTER SCHEMA dovaryn_core
            OWNER TO dovaryn_migrator;

        history_exists_in_public :=
                to_regclass('public.flyway_schema_history') IS NOT NULL;

        history_exists_in_target :=
                to_regclass('dovaryn_core.flyway_schema_history') IS NOT NULL;

        IF history_exists_in_public AND history_exists_in_target THEN
            RAISE EXCEPTION
                'Flyway history exists in both schemas. Manual reconciliation is required.';
        END IF;

        IF NOT history_exists_in_public AND NOT history_exists_in_target THEN
            RAISE EXCEPTION
                'Flyway history was not found in either schema.';
        END IF;

        IF history_exists_in_public THEN
            SELECT EXISTS (SELECT 1
                           FROM public.flyway_schema_history
                           WHERE version = '19'
                             AND success)
            INTO expected_baseline_exists;
        ELSE
            SELECT EXISTS (SELECT 1
                           FROM dovaryn_core.flyway_schema_history
                           WHERE version = '19'
                             AND success)
            INTO expected_baseline_exists;
        END IF;

        IF NOT expected_baseline_exists THEN
            RAISE EXCEPTION
                'Expected successful Flyway V19 before schema preparation.';
        END IF;

        IF history_exists_in_public THEN
            ALTER TABLE public.flyway_schema_history
                SET SCHEMA dovaryn_core;
        END IF;

        -- V35 must not already be applied when this pre-migration script runs.
        IF EXISTS (SELECT 1
                   FROM dovaryn_core.flyway_schema_history
                   WHERE version = '35'
                     AND success) THEN
            RAISE EXCEPTION
                'Flyway V35 is already applied. Existing-schema preparation must run before V35.';
        END IF;

        ALTER TABLE dovaryn_core.flyway_schema_history
            OWNER TO dovaryn_migrator;
    END
$$;

COMMIT;
