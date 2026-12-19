package com.lcsalvess.dovaryn.integration.infrastructure.database;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.callback.Callback;
import org.flywaydb.core.api.callback.Context;
import org.flywaydb.core.api.callback.Event;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Verifies against a real PostgreSQL instance that the schema migrated as
 * {@code dovaryn_migrator}, including the runtime privilege callback,
 * grants {@code dovaryn_api} exactly what the application needs.
 *
 * <p>Regular tests run as the schema owner, so missing grants (such as UPDATE
 * on checking_accounts) would otherwise go unnoticed.
 *
 * <p>Also verifies that application objects and Flyway history reside in the
 * dedicated {@code dovaryn_core} schema, that the runtime role cannot create
 * objects in either schema, and that ledger append-only triggers remain enabled.
 *
 * <p>The {@code afterMigrate} callback automatically invokes a restricted
 * administrative helper after V35 to revoke the migration role's temporary
 * CREATE privilege on {@code public}. No post-migration administrator action
 * is required.
 *
 * <p>Does not use the Spring application context. Tests are skipped when the
 * required environment variables are missing. The CI {@code least-privilege}
 * job configures them. Requires an empty database with roles provisioned by
 * {@code scripts/db/bootstrap-roles.sql}.
 *
 * <p>Must run before {@code RuntimePrivilegesEndToEndTests} against the same
 * database. This test verifies migrations from an empty database, including
 * the Flyway session timezone and the transition to {@code dovaryn_core}. The
 * CI job runs both classes in separate steps, in this order.
 */
class LeastPrivilegeSmokeTests {

  private static final String PERMISSION_DENIED = "42501";

  private static final String CORE_SCHEMA = "dovaryn_core";

  private static String url;
  private static String migratorUser;
  private static String migratorPassword;
  private static String appUser;
  private static String appPassword;

  @BeforeAll
  static void migrateAsMigrator() throws SQLException {
    url = System.getenv("PRIVILEGE_TEST_DB_URL");
    migratorUser = System.getenv("PRIVILEGE_TEST_MIGRATOR_USER");
    migratorPassword = System.getenv("PRIVILEGE_TEST_MIGRATOR_PASSWORD");
    appUser = System.getenv("PRIVILEGE_TEST_APP_USER");
    appPassword = System.getenv("PRIVILEGE_TEST_APP_PASSWORD");

    assumeTrue(
        url != null && migratorUser != null && migratorPassword != null
            && appUser != null && appPassword != null,
        "PRIVILEGE_TEST_* environment variables are not set"
    );

    assertTrue(
        hasSchemaPrivilege(migratorUser, "public", "CREATE"),
        "Bootstrap must grant temporary CREATE on public before V35."
    );

    Flyway.configure()
        .dataSource(url, migratorUser, migratorPassword)
        .defaultSchema(CORE_SCHEMA)
        .locations("filesystem:database/migration")
        .callbackLocations(
            "filesystem:database/migration",
            "filesystem:database/callback"
        )
        .callbacks(timezoneVerificationCallback())
        .load()
        .migrate();

    assertFalse(
        hasSchemaPrivilege(migratorUser, "public", "CREATE"),
        "The afterMigrate callback must revoke temporary CREATE on public."
    );
  }

  @Test
  @DisplayName("Application objects and Flyway history reside only in the dedicated schema")
  void shouldKeepApplicationObjectsInDedicatedSchema() throws SQLException {
    String sql =
        """
        SELECT
            to_regclass('dovaryn_core.accounts') IS NOT NULL
            AND to_regclass('dovaryn_core.addresses') IS NOT NULL
            AND to_regclass('dovaryn_core.audit_events') IS NOT NULL
            AND to_regclass('dovaryn_core.audit_event_query_snapshots') IS NOT NULL
            AND to_regclass('dovaryn_core.audit_event_query_snapshot_items') IS NOT NULL
            AND to_regclass('dovaryn_core.checking_accounts') IS NOT NULL
            AND to_regclass('dovaryn_core.clients') IS NOT NULL
            AND to_regclass('dovaryn_core.savings_accounts') IS NOT NULL
            AND to_regclass('dovaryn_core.transaction_idempotency_requests') IS NOT NULL
            AND to_regclass('dovaryn_core.transactions') IS NOT NULL
            AND to_regclass('dovaryn_core.users') IS NOT NULL
            AND to_regclass('dovaryn_core.flyway_schema_history') IS NOT NULL
            AND to_regclass('dovaryn_core.account_number_seq') IS NOT NULL
            AND to_regclass('dovaryn_core.employee_id_seq') IS NOT NULL
            AND to_regprocedure('dovaryn_core.next_employee_id()') IS NOT NULL
            AND to_regprocedure('dovaryn_core.audit_events_reject_change()') IS NOT NULL
            AND to_regprocedure('dovaryn_core.transactions_reject_change()') IS NOT NULL
            AND to_regprocedure('dovaryn_core.validate_user_identity_before_insert()') IS NOT NULL
            AND to_regprocedure('dovaryn_core.prevent_user_identity_update()') IS NOT NULL
            AND to_regclass('public.accounts') IS NULL
            AND to_regclass('public.addresses') IS NULL
            AND to_regclass('public.audit_events') IS NULL
            AND to_regclass('public.audit_event_query_snapshots') IS NULL
            AND to_regclass('public.audit_event_query_snapshot_items') IS NULL
            AND to_regclass('public.checking_accounts') IS NULL
            AND to_regclass('public.clients') IS NULL
            AND to_regclass('public.savings_accounts') IS NULL
            AND to_regclass('public.transaction_idempotency_requests') IS NULL
            AND to_regclass('public.transactions') IS NULL
            AND to_regclass('public.users') IS NULL
            AND to_regclass('public.flyway_schema_history') IS NULL
            AND to_regclass('public.account_number_seq') IS NULL
            AND to_regclass('public.employee_id_seq') IS NULL
            AND to_regprocedure('public.next_employee_id()') IS NULL
            AND to_regprocedure('public.audit_events_reject_change()') IS NULL
            AND to_regprocedure('public.transactions_reject_change()') IS NULL
            AND to_regprocedure('public.validate_user_identity_before_insert()') IS NULL
            AND to_regprocedure('public.prevent_user_identity_update()') IS NULL
        """;

    try (Connection connection = DriverManager.getConnection(
        url, migratorUser, migratorPassword
    );
         Statement statement = connection.createStatement();
         ResultSet resultSet = statement.executeQuery(sql)) {
      assertTrue(resultSet.next());
      assertTrue(
          resultSet.getBoolean(1),
          "Application objects and Flyway history must reside exclusively in dovaryn_core."
      );
    }
  }

  @Test
  @DisplayName("Runtime role has only the required schema privileges")
  void shouldRestrictRuntimeSchemaPrivileges() throws SQLException {
    String sql =
        """
        SELECT
            has_schema_privilege(current_user, 'dovaryn_core', 'USAGE'),
            has_schema_privilege(current_user, 'dovaryn_core', 'CREATE'),
            has_schema_privilege(current_user, 'public', 'CREATE')
        """;

    try (Connection connection = DriverManager.getConnection(
        url, appUser, appPassword
    );
         Statement statement = connection.createStatement();
         ResultSet resultSet = statement.executeQuery(sql)) {
      assertTrue(resultSet.next());
      assertTrue(resultSet.getBoolean(1), "Runtime role must have USAGE on dovaryn_core.");
      assertFalse(resultSet.getBoolean(2), "Runtime role must not have CREATE on dovaryn_core.");
      assertFalse(resultSet.getBoolean(3), "Runtime role must not have CREATE on public.");
    }
  }

  @Test
  @DisplayName("Migration role retains only the required schema privileges after V35")
  void shouldFinalizeMigratorLegacySchemaPrivileges() throws SQLException {
    String sql =
        """
        SELECT
            EXISTS (
                SELECT 1
                FROM dovaryn_core.flyway_schema_history
                WHERE version = '35'
                  AND success
            ),
            has_schema_privilege(
                'dovaryn_migrator', 'dovaryn_core', 'CREATE'
            ),
            has_schema_privilege(
                'dovaryn_migrator', 'public', 'CREATE'
            )
        """;

    try (Connection connection = DriverManager.getConnection(
        url, migratorUser, migratorPassword
    );
         Statement statement = connection.createStatement();
         ResultSet resultSet = statement.executeQuery(sql)) {

      assertTrue(resultSet.next());

      assertTrue(resultSet.getBoolean(1), "V35 must be successfully applied.");
      assertTrue(
          resultSet.getBoolean(2),
          "Migrator must retain CREATE on dovaryn_core."
      );
      assertFalse(
          resultSet.getBoolean(3),
          "Migrator must not retain CREATE on public after V35."
      );
    }
  }

  @Test
  @DisplayName("Administrative helper has restricted ownership and execution")
  void shouldRestrictAdministrativeHelper() throws SQLException {
    String sql =
        """
        SELECT
            p.proowner = n.nspowner,
            p.prosecdef,
            COALESCE(
                p.proconfig @> ARRAY['search_path=pg_catalog, pg_temp'],
                FALSE
            ),
            has_schema_privilege(
                'dovaryn_migrator', 'dovaryn_admin', 'USAGE'
            ),
            NOT has_schema_privilege(
                'dovaryn_migrator', 'dovaryn_admin', 'CREATE'
            ),
            NOT has_schema_privilege(
                'dovaryn_api', 'dovaryn_admin', 'USAGE'
            ),
            has_function_privilege(
                'dovaryn_migrator', p.oid, 'EXECUTE'
            ),
            NOT has_function_privilege(
                'dovaryn_api', p.oid, 'EXECUTE'
            )
        FROM pg_proc p
        JOIN pg_namespace n ON n.oid = p.pronamespace
        WHERE p.oid =
            to_regprocedure(
                'dovaryn_admin.revoke_migrator_create_on_public()'
            )
        """;

    try (Connection connection = DriverManager.getConnection(
        url, migratorUser, migratorPassword
    );
         Statement statement = connection.createStatement();
         ResultSet resultSet = statement.executeQuery(sql)) {

      assertTrue(resultSet.next(), "Administrative helper must exist.");

      assertTrue(resultSet.getBoolean(1), "Function owner must own its schema.");
      assertTrue(resultSet.getBoolean(2), "Function must use SECURITY DEFINER.");
      assertTrue(resultSet.getBoolean(3), "Function search_path must be fixed.");
      assertTrue(resultSet.getBoolean(4), "Migrator must have schema USAGE.");
      assertTrue(resultSet.getBoolean(5), "Migrator must not have schema CREATE.");
      assertTrue(resultSet.getBoolean(6), "Runtime must not access the admin schema.");
      assertTrue(resultSet.getBoolean(7), "Migrator must execute the helper.");
      assertTrue(resultSet.getBoolean(8), "Runtime must not execute the helper.");

      assertFalse(resultSet.next(), "Only one administrative helper is expected.");
    }
  }

  @Test
  @DisplayName("Runtime can execute only the explicitly granted employee ID function")
  void shouldRestrictTriggerFunctionExecution() throws SQLException {
    List<String> triggerFunctions = List.of(
        "dovaryn_core.audit_events_reject_change()",
        "dovaryn_core.transactions_reject_change()",
        "dovaryn_core.validate_user_identity_before_insert()",
        "dovaryn_core.prevent_user_identity_update()"
    );

    assertTrue(
        appHasFunctionPrivilege(
            "dovaryn_core.next_employee_id()",
            "EXECUTE"
        ),
        "Runtime role must be able to execute next_employee_id()."
    );

    for (String function : triggerFunctions) {
      assertFalse(
          appHasFunctionPrivilege(function, "EXECUTE"),
          () -> "Runtime role must not directly execute trigger function: " + function
      );
    }
  }

  @Test
  @DisplayName("Migration role can invoke the administrative helper repeatedly")
  void shouldAllowMigratorToInvokeAdministrativeHelper() throws SQLException {
    String sql =
        "SELECT dovaryn_admin.revoke_migrator_create_on_public()";

    assertDoesNotThrow(() -> executeAsMigrator(sql));
    assertDoesNotThrow(() -> executeAsMigrator(sql));

    assertFalse(
        hasSchemaPrivilege(migratorUser, "public", "CREATE"),
        "Repeated helper invocation must not reopen CREATE on public."
    );
  }

  @Test
  @DisplayName("Runtime role can lock the base account table with FOR UPDATE")
  void shouldLockAccountBaseTable() {
    assertDoesNotThrow(() -> executeAsApp(
        "SELECT id FROM dovaryn_core.accounts FOR UPDATE"
    ));
  }

  @Test
  @DisplayName("Runtime role can do the work it needs")
  void shouldAllowRuntimeOperations() {
    List<String> allowed = List.of(
        // SELECT privileges
        "SELECT 1 FROM dovaryn_core.accounts LIMIT 1",
        "SELECT 1 FROM dovaryn_core.addresses LIMIT 1",
        "SELECT 1 FROM dovaryn_core.audit_events LIMIT 1",
        "SELECT 1 FROM dovaryn_core.audit_event_query_snapshots LIMIT 1",
        "SELECT 1 FROM dovaryn_core.audit_event_query_snapshot_items LIMIT 1",
        "SELECT 1 FROM dovaryn_core.checking_accounts LIMIT 1",
        "SELECT 1 FROM dovaryn_core.clients LIMIT 1",
        "SELECT 1 FROM dovaryn_core.savings_accounts LIMIT 1",
        "SELECT 1 FROM dovaryn_core.transactions LIMIT 1",
        "SELECT 1 FROM dovaryn_core.users LIMIT 1",

        // Accounts: permitted UPDATE columns
        "UPDATE dovaryn_core.accounts "
            + "SET balance = balance, status = status WHERE false",

        // Clients: permitted UPDATE columns
        "UPDATE dovaryn_core.clients "
            + "SET name = name, email = email, phone_number = phone_number "
            + "WHERE false",

        // Addresses: permitted UPDATE columns
        "UPDATE dovaryn_core.addresses SET "
            + "city = city, "
            + "complement = complement, "
            + "neighborhood = neighborhood, "
            + "postal_code = postal_code, "
            + "state = state, "
            + "street_name = street_name, "
            + "street_number = street_number "
            + "WHERE false",

        // Savings accounts: permitted UPDATE columns
        "UPDATE dovaryn_core.savings_accounts "
            + "SET last_yield_date = last_yield_date, "
            + "last_yield_processed_date = last_yield_processed_date "
            + "WHERE false",

        // Users: permitted UPDATE columns.
        // full_name is intentionally excluded after the legacy backfill.
        "UPDATE dovaryn_core.users "
            + "SET password = password, "
            + "active = active, "
            + "token_version = token_version, "
            + "updated_at = updated_at, "
            + "role = role "
            + "WHERE false",

        // Employee ID generation: function execution is permitted.
        "SELECT dovaryn_core.next_employee_id()",

        // Audit query snapshots: permitted DELETE operations
        "DELETE FROM dovaryn_core.audit_event_query_snapshots WHERE false",
        "DELETE FROM dovaryn_core.audit_event_query_snapshot_items WHERE false",

        // Idempotency records
        "UPDATE dovaryn_core.transaction_idempotency_requests "
            + "SET created_at = created_at WHERE false",
        "DELETE FROM dovaryn_core.transaction_idempotency_requests WHERE false",

        // Sequence access
        "SELECT nextval('dovaryn_core.account_number_seq')"
    );

    for (String sql : allowed) {
      assertDoesNotThrow(
          () -> executeAsApp(sql),
          () -> "Expected to be allowed: " + sql
      );
    }
  }

  @Test
  @DisplayName("Runtime role has INSERT privileges on required tables and user columns")
  void shouldHaveRequiredInsertPrivileges() throws SQLException {
    List<String> insertableTables = List.of(
        "dovaryn_core.accounts",
        "dovaryn_core.addresses",
        "dovaryn_core.audit_events",
        "dovaryn_core.audit_event_query_snapshots",
        "dovaryn_core.audit_event_query_snapshot_items",
        "dovaryn_core.checking_accounts",
        "dovaryn_core.clients",
        "dovaryn_core.savings_accounts",
        "dovaryn_core.transactions",
        "dovaryn_core.transaction_idempotency_requests"
    );

    for (String table : insertableTables) {
      assertTrue(
          appHasTablePrivilege(table, "INSERT"),
          () -> "Expected INSERT privilege on: " + table
      );
    }

    // Users: INSERT is granted only at the column level.
    List<String> insertableUserColumns = List.of(
        "employee_id",
        "full_name",
        "username",
        "email",
        "password",
        "role",
        "active",
        "token_version",
        "created_at",
        "updated_at"
    );

    for (String column : insertableUserColumns) {
      assertTrue(
          appHasColumnPrivilege(
              "dovaryn_core.users",
              column,
              "INSERT"
          ),
          () -> "Expected INSERT privilege on dovaryn_core.users." + column
      );
    }

    assertFalse(
        appHasTablePrivilege("dovaryn_core.users", "INSERT"),
        "The runtime role must not have table-level INSERT on users."
    );

    assertFalse(
        appHasColumnPrivilege(
            "dovaryn_core.users",
            "user_type",
            "INSERT"
        ),
        "The runtime role must not be allowed to insert user_type."
    );

    // full_name is insert-only after the legacy backfill.
    assertFalse(
        appHasColumnPrivilege(
            "dovaryn_core.users",
            "full_name",
            "UPDATE"
        ),
        "The runtime role must not be allowed to update full_name."
    );

    // The employee sequence must not be directly accessible.
    for (String privilege : List.of("USAGE", "SELECT", "UPDATE")) {
      assertFalse(
          appHasSequencePrivilege(
              "dovaryn_core.employee_id_seq",
              privilege
          ),
          () -> "The runtime role must not have "
              + privilege + " on employee_id_seq."
      );
    }
  }

  @Test
  @DisplayName("Runtime role is denied everything beyond its policy")
  void shouldDenyOperationsOutsidePolicy() {
    List<String> denied = List.of(
        // Financial and audit history are append-only
        "DELETE FROM dovaryn_core.transactions WHERE false",
        "UPDATE dovaryn_core.transactions SET amount = amount WHERE false",
        "DELETE FROM dovaryn_core.audit_events WHERE false",
        "UPDATE dovaryn_core.audit_events SET outcome = outcome WHERE false",

        // Audit query snapshots: UPDATE and TRUNCATE are not permitted.
        "UPDATE dovaryn_core.audit_event_query_snapshots "
            + "SET expires_at = expires_at WHERE false",
        "UPDATE dovaryn_core.audit_event_query_snapshot_items "
            + "SET position = position WHERE false",
        "TRUNCATE TABLE dovaryn_core.audit_event_query_snapshots, "
            + "dovaryn_core.audit_event_query_snapshot_items",

        // Physical deletion is forbidden
        "DELETE FROM dovaryn_core.accounts WHERE false",
        "DELETE FROM dovaryn_core.users WHERE false",
        "DELETE FROM dovaryn_core.clients WHERE false",
        "DELETE FROM dovaryn_core.checking_accounts WHERE false",

        // TRUNCATE is a separate privilege from DELETE
        "TRUNCATE TABLE dovaryn_core.transactions",
        "TRUNCATE TABLE dovaryn_core.audit_events",
        "TRUNCATE TABLE dovaryn_core.accounts CASCADE",

        // Physical deletion of the remaining business tables
        "DELETE FROM dovaryn_core.addresses WHERE false",
        "DELETE FROM dovaryn_core.savings_accounts WHERE false",

        // Forbidden UPDATE columns
        "UPDATE dovaryn_core.accounts SET id = id WHERE false",
        "UPDATE dovaryn_core.accounts SET client_id = client_id WHERE false",
        "UPDATE dovaryn_core.accounts SET account_number = account_number WHERE false",
        "UPDATE dovaryn_core.accounts SET account_digit = account_digit WHERE false",
        "UPDATE dovaryn_core.accounts SET account_type = account_type WHERE false",
        "UPDATE dovaryn_core.clients SET cpf = cpf WHERE false",
        "UPDATE dovaryn_core.clients SET address_id = address_id WHERE false",
        "UPDATE dovaryn_core.addresses SET id = id WHERE false",
        "UPDATE dovaryn_core.savings_accounts SET id = id WHERE false",
        "UPDATE dovaryn_core.users SET username = username WHERE false",
        "UPDATE dovaryn_core.users SET email = email WHERE false",
        "UPDATE dovaryn_core.users SET full_name = full_name WHERE false",
        "UPDATE dovaryn_core.users SET created_at = created_at WHERE false",
        "UPDATE dovaryn_core.users SET employee_id = employee_id WHERE false",
        "UPDATE dovaryn_core.users SET user_type = user_type WHERE false",
        "UPDATE dovaryn_core.checking_accounts SET id = id WHERE false",

        // Explicit user_type insertion is forbidden.
        """
            INSERT INTO dovaryn_core.users (
                employee_id,
                full_name,
                username,
                email,
                password,
                user_type,
                role,
                active,
                token_version,
                created_at,
                updated_at
            )
            VALUES (
                'EMP-999999',
                'Joe Doe',
                'privilege-probe',
                'privilege-probe@example.com',
                'encoded-password',
                'HUMAN',
                'EMPLOYEE',
                TRUE,
                0,
                CURRENT_TIMESTAMP,
                CURRENT_TIMESTAMP
            )
        """,

        // Direct employee sequence access is forbidden.
        "SELECT nextval('dovaryn_core.employee_id_seq')",

        // Flyway metadata is reserved for the migration role.
        "SELECT 1 FROM dovaryn_core.flyway_schema_history LIMIT 1",

        // Runtime role cannot create objects in either schema.
        "CREATE TABLE dovaryn_core.privilege_smoke_probe (id integer)",
        "CREATE TABLE public.privilege_smoke_probe (id integer)",

        // Runtime role cannot invoke administrative functions.
        "SELECT dovaryn_admin.revoke_migrator_create_on_public()"
    );

    for (String sql : denied) {
      SQLException exception = assertThrows(
          SQLException.class,
          () -> executeAsApp(sql),
          "Expected to be denied: " + sql
      );

      assertEquals(
          PERMISSION_DENIED,
          exception.getSQLState(),
          "Expected permission denied (42501) for: " + sql
      );
    }
  }

  @Test
  @DisplayName("Privileges are reapplied after being tampered with")
  void shouldReapplyPrivilegesOnNextMigrate() throws SQLException {
    try (Connection connection = DriverManager.getConnection(
        url, migratorUser, migratorPassword
    );
         Statement statement = connection.createStatement()) {
      statement.execute(
          "GRANT DELETE ON TABLE dovaryn_core.transactions TO "
              + appUser
      );

      statement.execute(
          "GRANT EXECUTE ON FUNCTION dovaryn_core.audit_events_reject_change() TO "
              + appUser
      );
    }

    Flyway.configure()
        .dataSource(url, migratorUser, migratorPassword)
        .defaultSchema(CORE_SCHEMA)
        .locations("filesystem:database/migration")
        .callbackLocations(
            "filesystem:database/migration",
            "filesystem:database/callback"
        )
        .load()
        .migrate();

    SQLException exception = assertThrows(
        SQLException.class,
        () -> executeAsApp("DELETE FROM dovaryn_core.transactions WHERE false")
    );

    assertEquals(PERMISSION_DENIED, exception.getSQLState());

    assertFalse(
        appHasFunctionPrivilege(
            "dovaryn_core.audit_events_reject_change()",
            "EXECUTE"
        ),
        "The callback must revoke unexpected EXECUTE privileges on trigger functions."
    );

    assertFalse(
        hasSchemaPrivilege(migratorUser, "public", "CREATE"),
        "The callback must keep public closed after subsequent migrations."
    );
  }

  @Test
  @DisplayName("Objects created later are closed to the runtime role until granted")
  void shouldNotGrantPrivilegesOnObjectsCreatedLater() throws SQLException {
    try (Connection connection = DriverManager.getConnection(
        url, migratorUser, migratorPassword
    );
         Statement statement = connection.createStatement()) {

      statement.execute(
          "DROP TABLE IF EXISTS dovaryn_core.privilege_default_probe"
      );
      statement.execute(
          "DROP SEQUENCE IF EXISTS dovaryn_core.privilege_default_probe_seq"
      );
      statement.execute(
          "DROP FUNCTION IF EXISTS dovaryn_core.privilege_default_probe()"
      );

      statement.execute(
          "CREATE TABLE dovaryn_core.privilege_default_probe (id integer)"
      );
      statement.execute(
          "CREATE SEQUENCE dovaryn_core.privilege_default_probe_seq"
      );
      statement.execute(
          """
          CREATE FUNCTION dovaryn_core.privilege_default_probe()
          RETURNS integer
          LANGUAGE sql
          AS 'SELECT 1'
          """
      );

      try {
        for (String privilege : List.of("SELECT", "INSERT", "UPDATE", "DELETE")) {
          assertFalse(
              appHasTablePrivilege(
                  "dovaryn_core.privilege_default_probe",
                  privilege
              ),
              () -> "A new table must not default to " + privilege
          );
        }

        for (String privilege : List.of("USAGE", "SELECT", "UPDATE")) {
          assertFalse(
              appHasSequencePrivilege(
                  "dovaryn_core.privilege_default_probe_seq",
                  privilege
              ),
              () -> "A new sequence must not default to " + privilege
          );
        }

        assertFalse(
            appHasFunctionPrivilege(
                "dovaryn_core.privilege_default_probe()",
                "EXECUTE"
            ),
            "A new function must not grant EXECUTE to the runtime role."
        );

        SQLException exception = assertThrows(
            SQLException.class,
            () -> executeAsApp(
                "SELECT dovaryn_core.privilege_default_probe()"
            ),
            "Runtime role must not execute a newly created function."
        );

        assertEquals(
            PERMISSION_DENIED,
            exception.getSQLState(),
            "Expected permission denied (42501) for the new function."
        );
      } finally {
        statement.execute(
            "DROP TABLE IF EXISTS dovaryn_core.privilege_default_probe"
        );
        statement.execute(
            "DROP SEQUENCE IF EXISTS dovaryn_core.privilege_default_probe_seq"
        );
        statement.execute(
            "DROP FUNCTION IF EXISTS dovaryn_core.privilege_default_probe()"
        );
      }
    }
  }

  @Test
  @DisplayName("Ledger append-only triggers exist and are enabled")
  void shouldKeepLedgerTriggersEnabled() throws SQLException {
    String sql =
        """
        SELECT tgname
        FROM pg_trigger
        WHERE tgrelid = 'dovaryn_core.transactions'::regclass
          AND NOT tgisinternal
          AND tgenabled = 'O'
        """;

    List<String> enabled = new ArrayList<>();

    try (Connection connection = DriverManager.getConnection(
        url, migratorUser, migratorPassword
    );
         Statement statement = connection.createStatement();
         ResultSet resultSet = statement.executeQuery(sql)) {

      while (resultSet.next()) {
        enabled.add(resultSet.getString(1));
      }
    }

    assertTrue(
        enabled.containsAll(List.of(
            "trg_transactions_no_update_delete",
            "trg_transactions_no_truncate"
        )),
        () -> "Missing or disabled ledger triggers. Enabled: " + enabled
    );
  }

  private static boolean hasSchemaPrivilege(
      String role,
      String schema,
      String privilege
  ) throws SQLException {
    String sql =
        """
        SELECT has_schema_privilege(?, ?, ?)
        """;

    try (Connection connection = DriverManager.getConnection(
        url, migratorUser, migratorPassword
    );
         PreparedStatement statement = connection.prepareStatement(sql)) {

      statement.setString(1, role);
      statement.setString(2, schema);
      statement.setString(3, privilege);

      try (ResultSet resultSet = statement.executeQuery()) {
        assertTrue(resultSet.next());
        return resultSet.getBoolean(1);
      }
    }
  }

  private static void executeAsMigrator(String sql) throws SQLException {
    try (Connection connection = DriverManager.getConnection(
        url, migratorUser, migratorPassword
    );
         Statement statement = connection.createStatement()) {
      statement.execute(sql);
    }
  }

  private static boolean appHasSequencePrivilege(
      String sequence,
      String privilege
  ) throws SQLException {
    String sql =
        """
        SELECT has_sequence_privilege(current_user, ?, ?)
        """;

    try (Connection connection = DriverManager.getConnection(
        url, appUser, appPassword
    );
         PreparedStatement statement = connection.prepareStatement(sql)) {

      statement.setString(1, sequence);
      statement.setString(2, privilege);

      try (var resultSet = statement.executeQuery()) {
        assertTrue(resultSet.next());
        return resultSet.getBoolean(1);
      }
    }
  }

  private static boolean appHasTablePrivilege(
      String table,
      String privilege
  ) throws SQLException {
    String sql =
        """
        SELECT has_table_privilege(current_user, ?, ?)
        """;

    try (Connection connection = DriverManager.getConnection(
        url, appUser, appPassword
    );
         PreparedStatement statement = connection.prepareStatement(sql)) {

      statement.setString(1, table);
      statement.setString(2, privilege);

      try (var resultSet = statement.executeQuery()) {
        assertTrue(resultSet.next());
        return resultSet.getBoolean(1);
      }
    }
  }

  private static boolean appHasColumnPrivilege(
      String table,
      String column,
      String privilege
  ) throws SQLException {
    String sql =
        """
        SELECT has_column_privilege(current_user, ?, ?, ?)
        """;

    try (Connection connection = DriverManager.getConnection(
        url, appUser, appPassword
    );
         PreparedStatement statement = connection.prepareStatement(sql)) {

      statement.setString(1, table);
      statement.setString(2, column);
      statement.setString(3, privilege);

      try (var resultSet = statement.executeQuery()) {
        assertTrue(resultSet.next());
        return resultSet.getBoolean(1);
      }
    }
  }

  private static boolean appHasFunctionPrivilege(
      String function,
      String privilege
  ) throws SQLException {
    String sql =
        """
        SELECT has_function_privilege(current_user, ?, ?)
        """;

    try (Connection connection = DriverManager.getConnection(
        url, appUser, appPassword
    );
         PreparedStatement statement = connection.prepareStatement(sql)) {

      statement.setString(1, function);
      statement.setString(2, privilege);

      try (ResultSet resultSet = statement.executeQuery()) {
        assertTrue(resultSet.next());
        return resultSet.getBoolean(1);
      }
    }
  }

  private static void executeAsApp(String sql) throws SQLException {
    try (Connection connection = DriverManager.getConnection(
        url, appUser, appPassword
    );
         Statement statement = connection.createStatement()) {
      statement.execute(sql);
    }
  }

  private static Callback timezoneVerificationCallback() {
    return new Callback() {
      @Override
      public boolean supports(Event event, Context context) {
        return event == Event.BEFORE_EACH_MIGRATE;
      }

      @Override
      public boolean canHandleInTransaction(Event event, Context context) {
        return true;
      }

      @Override
      public void handle(Event event, Context context) {
        try (Statement statement = context.getConnection().createStatement();
             ResultSet resultSet = statement.executeQuery(
                 "SELECT current_setting('TimeZone')"
             )) {

          assertTrue(resultSet.next());

          assertEquals(
              "America/Sao_Paulo",
              resultSet.getString(1),
              "Flyway migration connection must use America/Sao_Paulo"
          );

        } catch (SQLException exception) {
          throw new AssertionError(
              "Could not verify Flyway session timezone",
              exception
          );
        }
      }

      @Override
      public String getCallbackName() {
        return "TimezoneVerification";
      }
    };
  }
}
