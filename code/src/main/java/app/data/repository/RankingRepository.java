package app.data.repository;

import app.data.Database;
import app.domain.model.AreaRanking;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

public class RankingRepository {

    public List<AreaRanking> findAreaRankings(
        Integer typeIdFilter,
        String periodFilter
    ) throws SQLException {
        StringBuilder sql = new StringBuilder(
            """
            SELECT a.area_id, a.name AS area_name, l.city,
                   COUNT(act.activity_id) AS completed_count,
                   COALESCE(SUM(atp.points), 0) AS total_points,
                   (SELECT COUNT(*) FROM membership m WHERE m.area_id = a.area_id AND m.status = 'ACTIVE') AS member_count
            FROM area a
            JOIN location l ON l.location_id = a.location_id
            LEFT JOIN activity act ON act.area_id = a.area_id AND act.status = 'COMPLETED'
            """
        );

        if (typeIdFilter != null) {
            sql.append(" AND act.type_id = ? ");
        }
        if ("THIS_MONTH".equalsIgnoreCase(periodFilter)) {
            sql.append(
                " AND act.end_time >= DATE_FORMAT(NOW(), '%Y-%m-01') "
            );
        } else if ("LAST_30_DAYS".equalsIgnoreCase(periodFilter)) {
            sql.append(" AND act.end_time >= DATE_SUB(NOW(), INTERVAL 30 DAY) ");
        }

        sql.append(
            """
            LEFT JOIN activity_type atp ON atp.type_id = act.type_id
            WHERE a.status = 'ACTIVE'
            GROUP BY a.area_id, a.name, l.city
            ORDER BY total_points DESC, completed_count DESC, member_count DESC, a.name ASC
            """
        );

        List<AreaRanking> list = new ArrayList<>();
        try (
            Connection conn = Database.getConnection();
            PreparedStatement stmt = conn.prepareStatement(sql.toString())
        ) {
            if (typeIdFilter != null) {
                stmt.setInt(1, typeIdFilter);
            }
            try (ResultSet rs = stmt.executeQuery()) {
                int rank = 1;
                while (rs.next()) {
                    list.add(
                        new AreaRanking(
                            rank++,
                            rs.getInt("area_id"),
                            rs.getString("area_name"),
                            rs.getString("city"),
                            rs.getInt("completed_count"),
                            rs.getInt("total_points"),
                            rs.getInt("member_count")
                        )
                    );
                }
            }
        }
        return list;
    }
}
