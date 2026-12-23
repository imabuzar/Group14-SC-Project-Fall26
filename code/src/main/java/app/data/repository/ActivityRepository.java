package app.data.repository;

import app.data.Database;
import app.domain.model.Activity;
import app.domain.model.ActivityFieldValue;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class ActivityRepository {

    private static final String BASE_SELECT = """
        SELECT act.activity_id, act.area_id, act.type_id, act.location_id, act.created_by,
               act.title, act.description, act.venue_detail, act.start_time, act.end_time,
               act.status, act.created_at, act.updated_at,
               ar.name AS area_name,
               atp.name AS type_name,
               atp.points AS type_points,
               u.full_name AS creator_name,
               (SELECT COUNT(*) FROM attendance att WHERE att.activity_id = act.activity_id AND att.status = 'GOING') AS going_count,
               (SELECT COUNT(*) FROM attendance att WHERE att.activity_id = act.activity_id AND att.status = 'INTERESTED') AS interested_count,
               ua.status AS current_user_attendance
        FROM activity act
        JOIN area ar ON ar.area_id = act.area_id
        JOIN activity_type atp ON atp.type_id = act.type_id
        JOIN users u ON u.user_id = act.created_by
        LEFT JOIN attendance ua ON ua.activity_id = act.activity_id AND ua.user_id = ?
        """;

    private static final String SELECT_BY_AREA =
        BASE_SELECT +
        """
        WHERE act.area_id = ?
        ORDER BY act.start_time ASC
        """;

    private static final String SELECT_RECENT_FOR_USER =
        BASE_SELECT +
        """
        JOIN membership m ON m.area_id = act.area_id AND m.user_id = ? AND m.status = 'ACTIVE'
        WHERE ar.status = 'ACTIVE'
        ORDER BY (act.status = 'SCHEDULED' AND act.end_time >= NOW()) DESC, act.start_time ASC
        LIMIT ?
        """;

    private static final String SELECT_BY_ID =
        BASE_SELECT + " WHERE act.activity_id = ?";

    private static final String SELECT_FIELD_VALUES = """
        SELECT afv.value_id, afv.activity_id, afv.field_id,
               atf.field_name, atf.data_type, atf.is_required, afv.field_value
        FROM activity_field_value afv
        JOIN activity_type_field atf ON atf.field_id = afv.field_id
        WHERE afv.activity_id = ?
        ORDER BY atf.is_required DESC, atf.field_id ASC
        """;

    private static final String INSERT_ACTIVITY = """
        INSERT INTO activity (area_id, type_id, location_id, created_by, title, description, venue_detail, start_time, end_time, status)
        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 'SCHEDULED')
        """;

    private static final String INSERT_FIELD_VALUE = """
        INSERT INTO activity_field_value (activity_id, field_id, field_value)
        VALUES (?, ?, ?)
        ON DUPLICATE KEY UPDATE field_value = VALUES(field_value)
        """;

    private static final String UPDATE_STATUS = """
        UPDATE activity SET status = ? WHERE activity_id = ? AND status = 'SCHEDULED'
        """;

    private static final String UPDATE_ACTIVITY = """
        UPDATE activity
        SET type_id = ?, title = ?, description = ?, venue_detail = ?, start_time = ?, end_time = ?
        WHERE activity_id = ? AND status = 'SCHEDULED'
        """;

    private static final String DELETE_FIELD_VALUES = """
        DELETE FROM activity_field_value WHERE activity_id = ?
        """;

    private static final String COUNT_UPCOMING_FOR_USER = """
        SELECT COUNT(*)
        FROM activity act
        JOIN membership m ON m.area_id = act.area_id AND m.user_id = ? AND m.status = 'ACTIVE'
        JOIN area ar ON ar.area_id = act.area_id AND ar.status = 'ACTIVE'
        WHERE act.status = 'SCHEDULED' AND act.end_time >= NOW()
        """;

    private static final String COUNT_USER_GOING = """
        SELECT COUNT(*)
        FROM attendance att
        WHERE att.user_id = ? AND att.status = 'GOING'
        """;

    public List<Activity> findByArea(int areaId, int currentUserId)
        throws SQLException {
        List<Activity> list = new ArrayList<>();
        try (
            Connection conn = Database.getConnection();
            PreparedStatement stmt = conn.prepareStatement(SELECT_BY_AREA)
        ) {
            stmt.setInt(1, currentUserId);
            stmt.setInt(2, areaId);
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    list.add(mapActivity(rs));
                }
            }
        }
        return list;
    }

    public List<Activity> findRecentForUserAreas(int userId, int limit)
        throws SQLException {
        List<Activity> list = new ArrayList<>();
        try (
            Connection conn = Database.getConnection();
            PreparedStatement stmt = conn.prepareStatement(
                SELECT_RECENT_FOR_USER
            )
        ) {
            stmt.setInt(1, userId);
            stmt.setInt(2, userId);
            stmt.setInt(3, limit);
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    list.add(mapActivity(rs));
                }
            }
        }
        return list;
    }

    public Activity findById(int activityId, int currentUserId)
        throws SQLException {
        try (
            Connection conn = Database.getConnection();
            PreparedStatement stmt = conn.prepareStatement(SELECT_BY_ID)
        ) {
            stmt.setInt(1, currentUserId);
            stmt.setInt(2, activityId);
            try (ResultSet rs = stmt.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                return mapActivity(rs);
            }
        }
    }

    public List<ActivityFieldValue> findFieldValues(int activityId)
        throws SQLException {
        List<ActivityFieldValue> values = new ArrayList<>();
        try (
            Connection conn = Database.getConnection();
            PreparedStatement stmt = conn.prepareStatement(SELECT_FIELD_VALUES)
        ) {
            stmt.setInt(1, activityId);
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    values.add(
                        new ActivityFieldValue(
                            rs.getInt("value_id"),
                            rs.getInt("activity_id"),
                            rs.getInt("field_id"),
                            rs.getString("field_name"),
                            rs.getString("data_type"),
                            rs.getBoolean("is_required"),
                            rs.getString("field_value")
                        )
                    );
                }
            }
        }
        return values;
    }

    public Activity createActivity(
        int areaId,
        int typeId,
        Integer locationId,
        int createdBy,
        String title,
        String description,
        String venueDetail,
        LocalDateTime startTime,
        LocalDateTime endTime,
        Map<Integer, String> fieldValues
    ) throws SQLException {
        try (Connection conn = Database.getConnection()) {
            boolean originalAutoCommit = conn.getAutoCommit();
            conn.setAutoCommit(false);
            try {
                int activityId;
                try (
                    PreparedStatement stmt = conn.prepareStatement(
                        INSERT_ACTIVITY,
                        Statement.RETURN_GENERATED_KEYS
                    )
                ) {
                    stmt.setInt(1, areaId);
                    stmt.setInt(2, typeId);
                    if (locationId == null) {
                        stmt.setNull(3, Types.INTEGER);
                    } else {
                        stmt.setInt(3, locationId);
                    }
                    stmt.setInt(4, createdBy);
                    stmt.setString(5, title.trim());
                    stmt.setString(6, description.trim());
                    stmt.setString(7, venueDetail.trim());
                    stmt.setTimestamp(8, Timestamp.valueOf(startTime));
                    stmt.setTimestamp(9, Timestamp.valueOf(endTime));
                    stmt.executeUpdate();

                    try (ResultSet keys = stmt.getGeneratedKeys()) {
                        if (!keys.next()) {
                            throw new SQLException(
                                "Creating activity failed, no ID returned."
                            );
                        }
                        activityId = keys.getInt(1);
                    }
                }

                if (fieldValues != null && !fieldValues.isEmpty()) {
                    try (
                        PreparedStatement fvStmt = conn.prepareStatement(
                            INSERT_FIELD_VALUE
                        )
                    ) {
                        for (var entry : fieldValues.entrySet()) {
                            if (
                                entry.getValue() != null &&
                                !entry.getValue().isBlank()
                            ) {
                                fvStmt.setInt(1, activityId);
                                fvStmt.setInt(2, entry.getKey());
                                fvStmt.setString(3, entry.getValue().trim());
                                fvStmt.addBatch();
                            }
                        }
                        fvStmt.executeBatch();
                    }
                }

                conn.commit();
                return findById(activityId, createdBy);
            } catch (SQLException ex) {
                conn.rollback();
                throw ex;
            } finally {
                conn.setAutoCommit(originalAutoCommit);
            }
        }
    }

    public int updateStatus(int activityId, String status)
        throws SQLException {
        try (
            Connection conn = Database.getConnection();
            PreparedStatement stmt = conn.prepareStatement(UPDATE_STATUS)
        ) {
            stmt.setString(1, status);
            stmt.setInt(2, activityId);
            return stmt.executeUpdate();
        }
    }

    public boolean updateActivity(
        int activityId,
        int typeId,
        String title,
        String description,
        String venueDetail,
        LocalDateTime startTime,
        LocalDateTime endTime,
        Map<Integer, String> fieldValues
    ) throws SQLException {
        boolean updated = false;
        try (Connection conn = Database.getConnection()) {
            boolean originalAutoCommit = conn.getAutoCommit();
            conn.setAutoCommit(false);
            try {
                try (
                    PreparedStatement stmt = conn.prepareStatement(
                        UPDATE_ACTIVITY
                    )
                ) {
                    stmt.setInt(1, typeId);
                    stmt.setString(2, title.trim());
                    stmt.setString(3, description.trim());
                    stmt.setString(4, venueDetail.trim());
                    stmt.setTimestamp(5, Timestamp.valueOf(startTime));
                    stmt.setTimestamp(6, Timestamp.valueOf(endTime));
                    stmt.setInt(7, activityId);
                    updated = stmt.executeUpdate() > 0;
                }
                if (!updated) {
                    conn.rollback();
                    return false;
                }

                try (
                    PreparedStatement deleteStmt = conn.prepareStatement(
                        DELETE_FIELD_VALUES
                    )
                ) {
                    deleteStmt.setInt(1, activityId);
                    deleteStmt.executeUpdate();
                }

                if (fieldValues != null && !fieldValues.isEmpty()) {
                    try (
                        PreparedStatement fvStmt = conn.prepareStatement(
                            INSERT_FIELD_VALUE
                        )
                    ) {
                        for (var entry : fieldValues.entrySet()) {
                            if (
                                entry.getValue() != null &&
                                !entry.getValue().isBlank()
                            ) {
                                fvStmt.setInt(1, activityId);
                                fvStmt.setInt(2, entry.getKey());
                                fvStmt.setString(3, entry.getValue().trim());
                                fvStmt.addBatch();
                            }
                        }
                        fvStmt.executeBatch();
                    }
                }

                conn.commit();
            } catch (SQLException ex) {
                conn.rollback();
                throw ex;
            } finally {
                conn.setAutoCommit(originalAutoCommit);
            }
        }
        return updated;
    }

    public int countUpcomingForUser(int userId) throws SQLException {
        return countSingleInt(COUNT_UPCOMING_FOR_USER, userId);
    }

    public int countUserAttendances(int userId) throws SQLException {
        return countSingleInt(COUNT_USER_GOING, userId);
    }

    private int countSingleInt(String sql, int param) throws SQLException {
        try (
            Connection conn = Database.getConnection();
            PreparedStatement stmt = conn.prepareStatement(sql)
        ) {
            stmt.setInt(1, param);
            try (ResultSet rs = stmt.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        }
    }

    private Activity mapActivity(ResultSet rs) throws SQLException {
        return new Activity(
            rs.getInt("activity_id"),
            rs.getInt("area_id"),
            rs.getInt("type_id"),
            rs.getObject("location_id", Integer.class),
            rs.getInt("created_by"),
            rs.getString("title"),
            rs.getString("description"),
            rs.getString("venue_detail"),
            rs.getTimestamp("start_time").toLocalDateTime(),
            rs.getTimestamp("end_time").toLocalDateTime(),
            rs.getString("status"),
            rs.getTimestamp("created_at").toLocalDateTime(),
            rs.getTimestamp("updated_at").toLocalDateTime(),
            rs.getString("area_name"),
            rs.getString("type_name"),
            rs.getInt("type_points"),
            rs.getString("creator_name"),
            rs.getInt("going_count"),
            rs.getInt("interested_count"),
            rs.getString("current_user_attendance")
        );
    }
}
