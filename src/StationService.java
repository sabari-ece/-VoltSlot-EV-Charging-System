import java.sql.*;
import java.time.LocalTime;

public class StationService {

    // 1. Add New Charging Station (Owner)
    public void addStation(String name, String location, double basePrice) {
        String sql = "INSERT INTO stations (name, location, base_price_per_kwh) VALUES (?, ?, ?)";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setString(1, name);
            pstmt.setString(2, location);
            pstmt.setDouble(3, basePrice);
            pstmt.executeUpdate();
            System.out.println("Station '" + name + "' added successfully!");
        } catch (SQLException e) {
            System.out.println("Error adding station: " + e.getMessage());
        }
    }

    // 2. Add Charger to a Station (CCS2 for Car, TYPE_2 for Bike)
    public void addCharger(int stationId, String connectorType, double powerKw) {
        String sql = "INSERT INTO chargers (station_id, connector_type, power_kw, status) VALUES (?, ?, ?, 'AVAILABLE')";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setInt(1, stationId);
            pstmt.setString(2, connectorType.toUpperCase());
            pstmt.setDouble(3, powerKw);
            pstmt.executeUpdate();
            System.out.println("Charger (" + connectorType + " - " + powerKw + " kW) added to Station ID: " + stationId);
        } catch (SQLException e) {
            System.out.println("Error adding charger: " + e.getMessage());
        }
    }

    // 3. DYNAMIC PRICING ENGINE (Core Algorithm!)
    public double calculateDynamicPrice(int stationId, double basePrice) {
        double finalPrice = basePrice;
        int totalChargers = 0;
        int busyChargers = 0;

        String sql = "SELECT status FROM chargers WHERE station_id = ?";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setInt(1, stationId);
            ResultSet rs = pstmt.executeQuery();

            while (rs.next()) {
                totalChargers++;
                if ("BUSY".equalsIgnoreCase(rs.getString("status"))) {
                    busyChargers++;
                }
            }
        } catch (SQLException e) {
            System.out.println("Pricing Error: " + e.getMessage());
        }

        // Rule A: High Demand Surge (>75% chargers busy -> +30% extra)
        if (totalChargers > 0 && ((double) busyChargers / totalChargers) >= 0.75) {
            finalPrice += basePrice * 0.30;
        }

        // Rule B: Time-of-Day Pricing
        int currentHour = LocalTime.now().getHour();
        if (currentHour >= 18 && currentHour <= 22) {
            // Peak Evening Hours (6 PM - 10 PM) -> +20% surge
            finalPrice += basePrice * 0.20;
        } else if (currentHour >= 0 && currentHour <= 5) {
            // Off-Peak Night Hours (12 AM - 5 AM) -> 25% discount
            finalPrice -= basePrice * 0.25;
        }

        return Math.round(finalPrice * 100.0) / 100.0; // Round to 2 decimal places
    }

    // 4. View All Stations with Live Dynamic Prices & Available Chargers
    public void viewAllStations() {
        String sql = "SELECT s.id, s.name, s.location, s.base_price_per_kwh, " +
                "COUNT(c.id) AS total_chargers, " +
                "SUM(CASE WHEN c.status = 'AVAILABLE' THEN 1 ELSE 0 END) AS free_chargers " +
                "FROM stations s LEFT JOIN chargers c ON s.id = c.station_id " +
                "GROUP BY s.id";

        try (Connection conn = DBConnection.getConnection();
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(sql)) {

            System.out.println("\n--- LIVE EV CHARGING STATIONS ---");
            while (rs.next()) {
                int id = rs.getInt("id");
                String name = rs.getString("name");
                String loc = rs.getString("location");
                double basePrice = rs.getDouble("base_price_per_kwh");
                int total = rs.getInt("total_chargers");
                int free = rs.getInt("free_chargers");

                double livePrice = calculateDynamicPrice(id, basePrice);

                System.out.printf("ID: %d | %s (%s) | Free: %d/%d | Base: Rs.%.2f | LIVE RATE: Rs.%.2f/kWh\n",
                        id, name, loc, free, total, basePrice, livePrice);
            }
        } catch (SQLException e) {
            System.out.println("Error fetching stations: " + e.getMessage());
        }
    }
}
