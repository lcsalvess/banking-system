-- ============================================================
-- Move application objects to the dedicated Dovaryn schema
-- ============================================================
--
-- The target schema must be provisioned before this migration.
--
-- Local/production:
--   bootstrap-roles.sql and prepare-existing-schema.sql
--   provision the schema for dovaryn_migrator.
--
-- Test:
--   dovaryn_tester owns the test database and its schema.
--
-- The executing migration user must own the source objects
-- and have CREATE privilege on dovaryn_core.

DO
$$
    BEGIN
        IF NOT EXISTS (SELECT 1
                       FROM pg_namespace
                       WHERE nspname = 'dovaryn_core') THEN
            RAISE EXCEPTION
                'Schema dovaryn_core does not exist. Run the database preparation scripts first.';
        END IF;

        IF NOT has_schema_privilege(
                        current_user,
                        'dovaryn_core',
                        'CREATE'
               ) THEN
            RAISE EXCEPTION
                'Flyway user % does not have CREATE privilege on schema dovaryn_core.',
                current_user;
        END IF;
    END
$$;

-- ============================================================
-- Tables
-- ============================================================

ALTER TABLE public.accounts
    SET SCHEMA dovaryn_core;

ALTER TABLE public.addresses
    SET SCHEMA dovaryn_core;

ALTER TABLE public.audit_events
    SET SCHEMA dovaryn_core;

ALTER TABLE public.audit_event_query_snapshots
    SET SCHEMA dovaryn_core;

ALTER TABLE public.audit_event_query_snapshot_items
    SET SCHEMA dovaryn_core;

ALTER TABLE public.checking_accounts
    SET SCHEMA dovaryn_core;

ALTER TABLE public.clients
    SET SCHEMA dovaryn_core;

ALTER TABLE public.savings_accounts
    SET SCHEMA dovaryn_core;

ALTER TABLE public.transaction_idempotency_requests
    SET SCHEMA dovaryn_core;

ALTER TABLE public.transactions
    SET SCHEMA dovaryn_core;

ALTER TABLE public.users
    SET SCHEMA dovaryn_core;

-- ============================================================
-- Standalone sequences
-- ============================================================

ALTER SEQUENCE public.account_number_seq
    SET SCHEMA dovaryn_core;

-- Sequences owned by table columns are moved with their
-- respective tables. This handles employee_id_seq defensively
-- in case it remains in the original schema.

DO
$$
    BEGIN
        IF to_regclass('public.employee_id_seq') IS NOT NULL THEN
            ALTER SEQUENCE public.employee_id_seq
                SET SCHEMA dovaryn_core;
        END IF;
    END
$$;

-- ============================================================
-- Trigger functions
-- ============================================================

ALTER FUNCTION public.audit_events_reject_change()
    SET SCHEMA dovaryn_core;

ALTER FUNCTION public.transactions_reject_change()
    SET SCHEMA dovaryn_core;

ALTER FUNCTION public.validate_user_identity_before_insert()
    SET SCHEMA dovaryn_core;

ALTER FUNCTION public.prevent_user_identity_update()
    SET SCHEMA dovaryn_core;

ALTER FUNCTION public.next_employee_id()
    SET SCHEMA dovaryn_core;

-- ============================================================
-- Employee ID generator
-- ============================================================

-- The original function referenced public.employee_id_seq.
-- Recreate it using the new schema while preserving its
-- SECURITY DEFINER behavior and pinned search_path.

CREATE OR REPLACE FUNCTION dovaryn_core.next_employee_id()
    RETURNS VARCHAR(30)
    LANGUAGE plpgsql
    SECURITY DEFINER
    SET search_path = pg_catalog, pg_temp
AS
$$
DECLARE
    next_number BIGINT;
BEGIN
    next_number := nextval(
            'dovaryn_core.employee_id_seq'::regclass
                   );

    RETURN 'EMP-' ||
           LPAD(
                   next_number::TEXT,
                   GREATEST(6, LENGTH(next_number::TEXT)),
                   '0'
           );
END;
$$;

-- ============================================================
-- Remove legacy default privileges
-- ============================================================

-- Operates on the current migration user's default privileges.
--
-- Local/production: current_user is dovaryn_migrator.
-- Test: current_user is dovaryn_tester.
--
-- The runtime role is provisioned in local/production but may
-- not exist in the single-role test profile.

DO
$$
    BEGIN
        IF EXISTS (SELECT 1
                   FROM pg_roles
                   WHERE rolname = 'dovaryn_api') THEN
            EXECUTE
                'ALTER DEFAULT PRIVILEGES IN SCHEMA public
                 REVOKE ALL PRIVILEGES ON TABLES FROM dovaryn_api';

            EXECUTE
                'ALTER DEFAULT PRIVILEGES IN SCHEMA public
                 REVOKE ALL PRIVILEGES ON SEQUENCES FROM dovaryn_api';
        END IF;
    END
$$;
