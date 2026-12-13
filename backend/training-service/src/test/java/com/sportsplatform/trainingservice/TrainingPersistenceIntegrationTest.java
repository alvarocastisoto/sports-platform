package com.sportsplatform.trainingservice;

import liquibase.Contexts;
import liquibase.LabelExpression;
import liquibase.Liquibase;
import liquibase.database.jvm.JdbcConnection;
import liquibase.integration.spring.SpringLiquibase;
import liquibase.resource.ClassLoaderResourceAccessor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.junit.jupiter.api.Test;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.MountableFile;
import tools.jackson.databind.json.JsonMapper;

import javax.sql.DataSource;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.OffsetDateTime;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Testcontainers
class TrainingPersistenceIntegrationTest {

    private static final String TRAINING_USERNAME = "training_service";
    private static final String TRAINING_PASSWORD = "training-test-password";
    private static final String KEYCLOAK_USERNAME = "keycloak";
    private static final String KEYCLOAK_PASSWORD = "keycloak-test-password";

    @Container
    private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:18.7");

    @Test
    void migratesAndPersistsWorkoutsWhileEnforcingDatabaseIsolation() throws Exception {
        provisionTestDatabases();
        DataSource trainingDataSource = dataSource("training", TRAINING_USERNAME, TRAINING_PASSWORD);

        try (var connection = trainingDataSource.getConnection();
             var resources = new ClassLoaderResourceAccessor();
             var liquibase = new Liquibase("db/changelog/db.changelog-master.yaml", resources,
                     new JdbcConnection(connection))) {
            liquibase.update(2, new Contexts(), new LabelExpression());
        }
        assertEquals(2, countChangesets(trainingDataSource));

        UUID workoutId = UUID.randomUUID();
        String owner = "oidc-subject-opaque";
        OffsetDateTime performedAt = OffsetDateTime.parse("2026-12-08T10:15:00Z");
        insertWorkout(trainingDataSource, workoutId, owner, performedAt);

        var jdbc = JdbcClient.create(trainingDataSource);
        jdbc.sql("INSERT INTO workout_exercises(workout_id, position, exercise_name) VALUES (?, 0, ?)")
                .params(workoutId, "Press histórico").update();
        jdbc.sql("""
                INSERT INTO workout_sets(workout_id, exercise_position, position, repetitions, weight, weight_unit, weight_mode)
                VALUES (?, 0, 0, 8, 10, 'kg', 'TOTAL')
                """).param(workoutId).update();

        startApplicationAndApplyMigration(false);
        int appliedChangesets = countChangesets(trainingDataSource);
        assertEquals(5, appliedChangesets);
        runLiquibase(trainingDataSource);

        var catalog = new ExerciseCatalog(jdbc);
        catalog.create(owner, new CatalogInput("Press histórico", null, null, null));
        var workout = new WorkoutService(jdbc, catalog, new WorkoutOutbox(jdbc, new JsonMapper())).get(owner, workoutId);
        assertEquals(1, workout.revision());
        assertThrows(org.springframework.dao.DataIntegrityViolationException.class, () ->
                jdbc.sql("UPDATE workouts SET revision = 0 WHERE id = ?").param(workoutId).update());
        var exercise = workout.exercises().getFirst();
        assertEquals("Press histórico", exercise.exerciseName());
        assertNull(exercise.exerciseId());
        assertEquals(8, exercise.sets().getFirst().repetitions());

        assertEquals(appliedChangesets, countChangesets(trainingDataSource));
        assertWorkout(trainingDataSource, workoutId, owner, performedAt);
        assertHistoricalBackfill(jdbc, workoutId, owner, performedAt);
        assertTrainingCannotReadKeycloakData();
        assertKeycloakCannotConnectToTraining();
        assertUnsafeReprovisioningFailsWithoutChangingGrants();
    }

    private static void assertUnsafeReprovisioningFailsWithoutChangingGrants() throws Exception {
        try (Connection connection = DriverManager.getConnection(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
             Statement admin = connection.createStatement()) {
            admin.execute("GRANT keycloak TO training_service");
            assertProvisioningRejected("must not be a member");
            admin.execute("REVOKE keycloak FROM training_service");
            admin.execute("GRANT CONNECT ON DATABASE training TO PUBLIC, keycloak");
            assertProvisioningRejected("keycloak has CONNECT");
            try (ResultSet grants = admin.executeQuery(
                    "SELECT has_database_privilege('public', 'training', 'CONNECT')")) {
                assertTrue(grants.next());
                assertTrue(grants.getBoolean(1));
            }
        }
    }

    private static void assertProvisioningRejected(String reason) throws Exception {
        var result = executeProvisioning();
        assertTrue(result.getExitCode() != 0);
        assertTrue(result.getStderr().contains(reason), result.getStderr());
    }

    private static void provisionTestDatabases() throws Exception {
        Path setupScript = findRepositoryRoot().resolve("scripts/provision-training-db.sql");
        POSTGRES.copyFileToContainer(MountableFile.forHostPath(setupScript), "/tmp/provision-training-db.sql");
        runProvisioningScript();

        // The script deliberately leaves the new login password unset; this is test-only fixture setup.
        try (Connection connection = DriverManager.getConnection(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
             Statement statement = connection.createStatement()) {
            statement.execute("ALTER ROLE training_service PASSWORD '" + TRAINING_PASSWORD + "'");
            statement.execute("CREATE ROLE keycloak LOGIN PASSWORD '" + KEYCLOAK_PASSWORD + "'");
            statement.execute("CREATE DATABASE keycloak OWNER keycloak");
        }

        // Re-running the actual provisioning script must preserve both ownership and the role password.
        runProvisioningScript();
        try (Connection ignored = DriverManager.getConnection(
                databaseUrl("training"), TRAINING_USERNAME, TRAINING_PASSWORD)) {
            assertTrue(true);
        }

        try (Connection connection = DriverManager.getConnection(
                databaseUrl("keycloak"), KEYCLOAK_USERNAME, KEYCLOAK_PASSWORD);
             Statement statement = connection.createStatement()) {
            statement.execute("CREATE TABLE private_marker (value TEXT NOT NULL)");
            statement.execute("INSERT INTO private_marker (value) VALUES ('keycloak-only')");
        }
    }

    private static void runProvisioningScript() throws Exception {
        var result = executeProvisioning();
        assertEquals(0, result.getExitCode(), result.getStdout() + result.getStderr());
    }

    private static org.testcontainers.containers.Container.ExecResult executeProvisioning() throws Exception {
        return POSTGRES.execInContainer(
                "psql", "-v", "ON_ERROR_STOP=1", "-U", POSTGRES.getUsername(),
                "-d", "postgres", "-f", "/tmp/provision-training-db.sql");
    }

    private static void assertHistoricalBackfill(JdbcClient jdbc, UUID workoutId, String owner, OffsetDateTime performedAt) {
        assertEquals(0, jdbc.sql("SELECT count(*) FROM workout_outbox").query(Integer.class).single());
        jdbc.sql("UPDATE workouts SET revision = 4 WHERE id = ?").param(workoutId).update();
        jdbc.sql("""
                INSERT INTO workout_deletions(workout_id, revision)
                SELECT gen_random_uuid(), 3 FROM generate_series(1, 101)
                """).update();

        startApplicationAndApplyMigration(true);

        var snapshot = jdbc.sql("SELECT payload FROM workout_outbox WHERE workout_id = ? AND revision = 4")
                .param(workoutId).query(String.class).single();
        var event = new JsonMapper().readTree(snapshot);
        assertEquals("WorkoutUpdated", event.get("eventType").asString());
        assertEquals(4, event.get("revision").asLong());
        assertEquals(owner, event.get("subjectId").asString());
        assertEquals(performedAt.toInstant().toString(), event.get("performedAt").asString());
        var exercise = event.at("/exercises/0");
        assertTrue(exercise.get("exerciseId").isNull());
        assertEquals("Press histórico", exercise.get("exerciseName").asString());
        assertEquals(8, exercise.at("/sets/0/repetitions").asInt());
        assertEquals(101, jdbc.sql("""
                SELECT count(*) FROM workout_deletions d JOIN workout_outbox o USING (workout_id, revision)
                WHERE o.payload::jsonb ->> 'eventType' = 'WorkoutDeleted'
                  AND o.payload::jsonb ->> 'workoutId' = d.workout_id::text
                  AND o.payload::jsonb ->> 'revision' = '3'
                  AND o.payload::jsonb - ARRAY['eventId','eventType','schemaVersion','occurredAt','workoutId','revision']
                      = '{}'::jsonb
                """).query(Integer.class).single());
    }

    private static void startApplicationAndApplyMigration(boolean backfill) {
        try (ConfigurableApplicationContext context = new SpringApplicationBuilder(TrainingServiceApplication.class)
                .properties(
                        "spring.main.web-application-type=none",
                        "training.outbox.backfill-enabled=" + backfill,
                        "training.outbox.scheduling-enabled=false",
                        "TRAINING_DB_URL=" + databaseUrl("training"),
                        "TRAINING_DB_USERNAME=" + TRAINING_USERNAME,
                        "TRAINING_DB_PASSWORD=" + TRAINING_PASSWORD
                )
                .run()) {
            assertTrue(context.isActive());
            if (backfill) {
                var jdbc = context.getBean(JdbcClient.class);
                String query = "SELECT event_id FROM workout_outbox ORDER BY event_id";
                var eventIds = jdbc.sql(query).query(UUID.class).list();
                assertEquals(102, eventIds.size());
                context.getBean(WorkoutOutboxBackfill.class).run(new DefaultApplicationArguments());
                assertEquals(eventIds, jdbc.sql(query).query(UUID.class).list());
            }
        }
    }

    private static void runLiquibase(DataSource dataSource) throws Exception {
        SpringLiquibase liquibase = new SpringLiquibase();
        liquibase.setDataSource(dataSource);
        liquibase.setChangeLog("classpath:db/changelog/db.changelog-master.yaml");
        liquibase.afterPropertiesSet();
    }

    private static int countChangesets(DataSource dataSource) throws SQLException {
        try (Connection connection = dataSource.getConnection();
             Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery("SELECT COUNT(*) FROM databasechangelog")) {
            assertTrue(resultSet.next());
            return resultSet.getInt(1);
        }
    }

    private static void insertWorkout(
            DataSource dataSource, UUID id, String owner, OffsetDateTime performedAt
    ) throws SQLException {
        try (Connection connection = dataSource.getConnection();
             var statement = connection.prepareStatement(
                     "INSERT INTO workouts (id, owner, performed_at) VALUES (?, ?, ?)")) {
            statement.setObject(1, id);
            statement.setString(2, owner);
            statement.setObject(3, performedAt);
            assertEquals(1, statement.executeUpdate());
        }
    }

    private static void assertWorkout(
            DataSource dataSource, UUID id, String expectedOwner, OffsetDateTime expectedPerformedAt
    ) throws SQLException {
        try (Connection connection = dataSource.getConnection();
             var statement = connection.prepareStatement(
                     "SELECT owner, performed_at FROM workouts WHERE id = ?")) {
            statement.setObject(1, id);
            try (ResultSet resultSet = statement.executeQuery()) {
                assertTrue(resultSet.next());
                assertEquals(expectedOwner, resultSet.getString("owner"));
                assertEquals(expectedPerformedAt, resultSet.getObject("performed_at", OffsetDateTime.class));
                assertFalse(resultSet.next());
            }
        }
    }

    private static void assertTrainingCannotReadKeycloakData() throws SQLException {
        try (Connection connection = DriverManager.getConnection(
                databaseUrl("keycloak"), TRAINING_USERNAME, TRAINING_PASSWORD)) {
            SQLException failure = assertThrows(SQLException.class,
                    () -> connection.createStatement().executeQuery("SELECT value FROM private_marker"));
            assertEquals("42501", failure.getSQLState());
        }
    }

    private static void assertKeycloakCannotConnectToTraining() throws SQLException {
        SQLException failure = assertThrows(SQLException.class,
                () -> DriverManager.getConnection(databaseUrl("training"), KEYCLOAK_USERNAME, KEYCLOAK_PASSWORD));
        assertEquals("42501", failure.getSQLState());
    }

    private static DataSource dataSource(String database, String username, String password) {
        return new DriverManagerDataSource(databaseUrl(database), username, password);
    }

    private static String databaseUrl(String database) {
        return POSTGRES.getJdbcUrl().replaceFirst("/[^/?]+(?=\\?|$)", "/" + database);
    }

    private static Path findRepositoryRoot() throws Exception {
        Path directory = Path.of(System.getProperty("user.dir")).toAbsolutePath();
        while (directory != null) {
            if (Files.isRegularFile(directory.resolve("scripts/provision-training-db.sql"))) {
                return directory;
            }
            directory = directory.getParent();
        }
        throw new IllegalStateException("Cannot locate scripts/provision-training-db.sql from user.dir");
    }
}
