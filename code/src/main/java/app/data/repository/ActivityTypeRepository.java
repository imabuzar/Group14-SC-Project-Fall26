package app.data.repository;

import app.data.Database;
import app.domain.model.ActivityType;
import app.domain.model.ActivityTypeField;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

public class ActivityTypeRepository {

    private static final String SELECT_ACTIVE = """
        SELECT type_id, name, description, points, is_active
        FROM activity_type
        WHERE is_active = TRUE
        ORDER BY name ASC
        """;

    private static final String SELECT_ALL = """
        SELECT type_id, name, description, points, is_active
        FROM activity_type
        ORDER BY is_active DESC, name ASC
        """;

    private static final String SELECT_BY_ID = """
        SELECT type_id, name, description, points, is_active
        FROM activity_type
        WHERE type_id = ?
        """;

    private static final String SELECT_FIELDS = """
        SELECT field_id, type_id, field_name, data_type, is_required
        FROM activity_type_field
        WHERE type_id = ?
        ORDER BY is_required DESC, field_id ASC
        """;

    private static final String INSERT_TYPE = """
        INSERT INTO activity_type (name, description, points, is_active)
        VALUES (?, ?, ?, TRUE)
        """;

    private static final String UPDATE_TYPE = """
        UPDATE activity_type
        SET name = ?, description = ?, points = ?, is_active = ?
        WHERE type_id = ?
        """;

    private static final String INSERT_FIELD = """
        INSERT INTO activity_type_field (type_id, field_name, data_type, is_required)
        VALUES (?, ?, ?, ?)
        """;

    private static final String DELETE_FIELD = """
        DELETE FROM activity_type_field WHERE field_id = ?
        """;

    private static final String FIELD_IN_USE = """
        SELECT COUNT(*) FROM activity_field_value WHERE field_id = ?
        """;

    public List<ActivityType> findActive() throws SQLException {
        return queryTypes(SELECT_ACTIVE);
    }

    public List<ActivityType> findAll() throws SQLException {
        return queryTypes(SELECT_ALL);
    }

    public ActivityType findById(int typeId) throws SQLException {
        try (
            Connection conn = Database.getConnection();
            PreparedStatement stmt = conn.prepareStatement(SELECT_BY_ID)
        ) {
            stmt.setInt(1, typeId);
            try (ResultSet rs = stmt.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                return new ActivityType(
                    rs.getInt("type_id"),
                    rs.getString("name"),
                    rs.getString("description"),
                    rs.getInt("points"),
                    rs.getBoolean("is_active")
                );
            }
        }
    }

    private List<ActivityType> queryTypes(String sql) throws SQLException {
        List<ActivityType> list = new ArrayList<>();
        try (
            Connection conn = Database.getConnection();
            PreparedStatement stmt = conn.prepareStatement(sql);
            ResultSet rs = stmt.executeQuery()
        ) {
            while (rs.next()) {
                list.add(
                    new ActivityType(
                        rs.getInt("type_id"),
                        rs.getString("name"),
                        rs.getString("description"),
                        rs.getInt("points"),
                        rs.getBoolean("is_active")
                    )
                );
            }
        }
        return list;
    }

    public List<ActivityTypeField> findFieldsByType(int typeId)
        throws SQLException {
        List<ActivityTypeField> fields = new ArrayList<>();
        try (
            Connection conn = Database.getConnection();
            PreparedStatement stmt = conn.prepareStatement(SELECT_FIELDS)
        ) {
            stmt.setInt(1, typeId);
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    fields.add(
                        new ActivityTypeField(
                            rs.getInt("field_id"),
                            rs.getInt("type_id"),
                            rs.getString("field_name"),
                            rs.getString("data_type"),
                            rs.getBoolean("is_required")
                        )
                    );
                }
            }
        }
        return fields;
    }

    public ActivityType createType(String name, String description, int points)
        throws SQLException {
        try (
            Connection conn = Database.getConnection();
            PreparedStatement stmt = conn.prepareStatement(
                INSERT_TYPE,
                Statement.RETURN_GENERATED_KEYS
            )
        ) {
            stmt.setString(1, name.trim());
            stmt.setString(2, description == null ? "" : description.trim());
            stmt.setInt(3, points);
            stmt.executeUpdate();
            try (ResultSet keys = stmt.getGeneratedKeys()) {
                if (!keys.next()) {
                    throw new SQLException(
                        "Creating activity type failed, no ID returned."
                    );
                }
                return new ActivityType(
                    keys.getInt(1),
                    name.trim(),
                    description == null ? "" : description.trim(),
                    points,
                    true
                );
            }
        }
    }

    public void updateType(
        int typeId,
        String name,
        String description,
        int points,
        boolean isActive
    ) throws SQLException {
        try (
            Connection conn = Database.getConnection();
            PreparedStatement stmt = conn.prepareStatement(UPDATE_TYPE)
        ) {
            stmt.setString(1, name.trim());
            stmt.setString(2, description == null ? "" : description.trim());
            stmt.setInt(3, points);
            stmt.setBoolean(4, isActive);
            stmt.setInt(5, typeId);
            stmt.executeUpdate();
        }
    }

    public ActivityTypeField addField(
        int typeId,
        String fieldName,
        String dataType,
        boolean isRequired
    ) throws SQLException {
        try (
            Connection conn = Database.getConnection();
            PreparedStatement stmt = conn.prepareStatement(
                INSERT_FIELD,
                Statement.RETURN_GENERATED_KEYS
            )
        ) {
            stmt.setInt(1, typeId);
            stmt.setString(2, fieldName.trim());
            stmt.setString(3, dataType);
            stmt.setBoolean(4, isRequired);
            stmt.executeUpdate();
            try (ResultSet keys = stmt.getGeneratedKeys()) {
                if (!keys.next()) {
                    throw new SQLException(
                        "Creating activity field failed, no ID returned."
                    );
                }
                return new ActivityTypeField(
                    keys.getInt(1),
                    typeId,
                    fieldName.trim(),
                    dataType,
                    isRequired
                );
            }
        }
    }

    public boolean isFieldInUse(int fieldId) throws SQLException {
        try (
            Connection conn = Database.getConnection();
            PreparedStatement stmt = conn.prepareStatement(FIELD_IN_USE)
        ) {
            stmt.setInt(1, fieldId);
            try (ResultSet rs = stmt.executeQuery()) {
                return rs.next() && rs.getInt(1) > 0;
            }
        }
    }

    public void deleteField(int fieldId) throws SQLException {
        try (
            Connection conn = Database.getConnection();
            PreparedStatement stmt = conn.prepareStatement(DELETE_FIELD)
        ) {
            stmt.setInt(1, fieldId);
            stmt.executeUpdate();
        }
    }
}
