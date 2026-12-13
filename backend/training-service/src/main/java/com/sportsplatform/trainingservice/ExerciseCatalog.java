package com.sportsplatform.trainingservice;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.text.Normalizer;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

record CatalogInput(@NotBlank @Size(max = 200) String name,
                    @Size(max = 100) String variant,
                    @Size(max = 100) String equipment,
                    @Size(max = 30) List<@NotBlank @Size(max = 200) String> aliases) { }

record CatalogExercise(UUID exerciseId, String name, String variant, String equipment, List<String> aliases) { }

@Service
class ExerciseCatalog {
    private static final String SELECT = """
            SELECT e.id, e.name, e.variant, e.equipment,
                   ARRAY(SELECT a.alias FROM exercise_aliases a WHERE a.exercise_id = e.id
                         ORDER BY a.normalized_alias) AS aliases
            FROM exercise_catalog e WHERE e.owner = :owner AND e.active
            """;

    private final JdbcClient jdbc;

    ExerciseCatalog(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    List<CatalogExercise> search(String owner, String query) {
        if (query.length() > 200) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        return read(jdbc.sql(SELECT + """
                        AND (strpos(e.normalized_name, :term) > 0
                          OR strpos(e.normalized_variant, :term) > 0
                          OR strpos(e.normalized_equipment, :term) > 0
                          OR EXISTS (SELECT 1 FROM exercise_aliases a WHERE a.exercise_id = e.id
                                     AND strpos(a.normalized_alias, :term) > 0))
                        ORDER BY e.normalized_name, e.normalized_variant, e.normalized_equipment
                        LIMIT 50
                        """)
                .param("owner", owner).param("term", normalize(query)));
    }

    CatalogExercise get(String owner, UUID id) {
        return read(jdbc.sql(SELECT + " AND e.id = :id").param("owner", owner).param("id", id))
                .stream().findFirst().orElseThrow(ExerciseCatalog::notFound);
    }

    private List<CatalogExercise> read(JdbcClient.StatementSpec statement) {
        return statement.query((rs, row) -> new CatalogExercise(
                rs.getObject("id", UUID.class), rs.getString("name"), rs.getString("variant"),
                rs.getString("equipment"), List.of((String[]) rs.getArray("aliases").getArray()))).list();
    }

    @Transactional
    CatalogExercise create(String owner, CatalogInput input) {
        return save(owner, UUID.randomUUID(), input, """
                INSERT INTO exercise_catalog(id, owner, name, variant, equipment,
                                             normalized_name, normalized_variant, normalized_equipment)
                VALUES (:id, :owner, :name, :variant, :equipment, :nameKey, :variantKey, :equipmentKey)
                """);
    }

    @Transactional
    CatalogExercise update(String owner, UUID id, CatalogInput input) {
        return save(owner, id, input, """
                UPDATE exercise_catalog SET name = :name, variant = :variant, equipment = :equipment,
                       normalized_name = :nameKey, normalized_variant = :variantKey, normalized_equipment = :equipmentKey
                WHERE id = :id AND owner = :owner AND active
                """);
    }

    private CatalogExercise save(String owner, UUID id, CatalogInput input, String sql) {
        String name = input.name().strip();
        String variant = input.variant() == null ? "" : input.variant().strip();
        String equipment = input.equipment() == null ? "" : input.equipment().strip();
        List<String> aliases = input.aliases() == null ? List.of() : input.aliases();
        var keys = new HashSet<String>();
        keys.add(normalize(name));
        for (String alias : aliases) {
            if (!keys.add(normalize(alias))) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        if (keys.contains("")) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);

        try {
            int rows = jdbc.sql(sql).param("id", id).param("owner", owner)
                    .param("name", name).param("variant", variant).param("equipment", equipment)
                    .param("nameKey", normalize(name)).param("variantKey", normalize(variant))
                    .param("equipmentKey", normalize(equipment)).update();
            if (rows == 0) throw notFound();
        } catch (DuplicateKeyException duplicate) {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }

        jdbc.sql("DELETE FROM exercise_aliases WHERE exercise_id = :id").param("id", id).update();
        for (String alias : aliases) {
            jdbc.sql("""
                            INSERT INTO exercise_aliases(exercise_id, alias, normalized_alias)
                            VALUES (:id, :alias, :key)
                            """)
                    .param("id", id).param("alias", alias.strip()).param("key", normalize(alias)).update();
        }
        return get(owner, id);
    }

    @Transactional
    void delete(String owner, UUID id) {
        int rows = jdbc.sql("UPDATE exercise_catalog SET active = FALSE WHERE id = :id AND owner = :owner AND active")
                .param("id", id).param("owner", owner).update();
        if (rows == 0) throw notFound();
    }

    UUID resolve(String owner, ExerciseInput exercise) {
        if (exercise.exerciseId() != null) {
            String key = normalize(exercise.exerciseName());
            CatalogExercise selected = get(owner, exercise.exerciseId());
            if (!normalize(selected.name()).equals(key)
                    && selected.aliases().stream().noneMatch(alias -> normalize(alias).equals(key))) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
            }
            return selected.exerciseId();
        }

        List<UUID> matches = exactMatches(owner, exercise.exerciseName());
        return matches.size() == 1 ? matches.getFirst() : null;
    }

    List<UUID> exactMatches(String owner, String name) {
        return jdbc.sql("""
                        SELECT e.id FROM exercise_catalog e
                        WHERE e.owner = :owner AND e.active
                          AND (e.normalized_name = :key OR EXISTS (
                              SELECT 1 FROM exercise_aliases a
                              WHERE a.exercise_id = e.id AND a.normalized_alias = :key))
                        LIMIT 2
                        """)
                .param("owner", owner).param("key", normalize(name)).query(UUID.class).list();
    }

    private static String normalize(String value) {
        if (value.indexOf('\0') >= 0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        return Normalizer.normalize(value, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT).replaceAll("(?U)\\s+", " ").strip();
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "EXERCISE_NOT_FOUND");
    }
}
