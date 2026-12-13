package com.sportsplatform.userservice.profile;

import java.time.ZoneId;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.SqlArrayValue;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
class ProfileService {
    private static final Set<String> TIME_ZONES = ZoneId.getAvailableZoneIds();
    private final JdbcTemplate jdbc;

    ProfileService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true)
    Profile get(String subject) {
        List<Profile> profiles = jdbc.query("""
                SELECT time_zone, unit_system, sports, goals FROM user_profiles WHERE subject = ?
                """, (rs, row) -> new Profile(
                rs.getString("time_zone"),
                Profile.UnitSystem.valueOf(rs.getString("unit_system")),
                List.of((String[]) rs.getArray("sports").getArray()),
                List.of((String[]) rs.getArray("goals").getArray())), subject);
        return profiles.isEmpty() ? Profile.defaults() : profiles.getFirst();
    }

    @Transactional
    Profile replace(String subject, Profile profile) {
        if (!TIME_ZONES.contains(profile.timeZone())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        List<String> sports = normalize(profile.sports());
        List<String> goals = normalize(profile.goals());
        jdbc.update("""
                INSERT INTO user_profiles (subject, time_zone, unit_system, sports, goals)
                VALUES (?, ?, ?, ?, ?)
                ON CONFLICT (subject) DO UPDATE SET
                    time_zone = excluded.time_zone, unit_system = excluded.unit_system,
                    sports = excluded.sports, goals = excluded.goals
                """, subject, profile.timeZone(), profile.unitSystem().name(),
                new SqlArrayValue("varchar", sports.toArray()), new SqlArrayValue("varchar", goals.toArray()));
        return new Profile(profile.timeZone(), profile.unitSystem(), sports, goals);
    }

    private static List<String> normalize(List<String> items) {
        var stripped = items.stream().map(String::strip).toList();
        if (new HashSet<>(stripped).size() != stripped.size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        return stripped;
    }
}
