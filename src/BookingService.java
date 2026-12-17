import java.sql.*;
import java.time.LocalDateTime;

public class BookingService {

    private final StationService stationService = new StationService();

    // 1. View Available Chargers at a Station
    public void viewAvailableChargers(int stationId) {
        String sql = "SELECT id, connector_type, power_kw, status FROM chargers WHERE station_id = ?";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setInt(1, stationId);
            ResultSet rs = pstmt.executeQuery();
            while (rs.next()) {
                System.out.printf("Charger ID: %d | Type: %s | Power: %.1f kW | Status: %s\n",
                        rs.getInt("id"), rs.getString("connector_type"),
                        rs.getDouble("power_kw"), rs.getString("status"));
            }
        } catch (SQLException e) {
            System.out.println("Error fetching chargers: " + e.getMessage());
        }
    }

    // 2. Reserve Slot with Row-Level Lock & 4-Digit Charger Unlock PIN
    public String reserveSlot(int userId, int chargerId, double requiredKwh) {
        Connection conn = null;
        try {
            conn = DBConnection.getConnection();
            conn.setAutoCommit(false);

            String checkSql = "SELECT c.status, c.power_kw, c.station_id, s.base_price_per_kwh " +
                    "FROM chargers c JOIN stations s ON c.station_id = s.id " +
                    "WHERE c.id = ? FOR UPDATE";

            PreparedStatement checkStmt = conn.prepareStatement(checkSql);
            checkStmt.setInt(1, chargerId);
            ResultSet rs = checkStmt.executeQuery();

            if (!rs.next()) {
                conn.rollback();
                return "Error: Invalid Charger ID!";
            }

            if (!"AVAILABLE".equalsIgnoreCase(rs.getString("status"))) {
                conn.rollback();
                return "Sorry! This charger is already BUSY/RESERVED.";
            }

            double powerKw = rs.getDouble("power_kw");
            int stationId = rs.getInt("station_id");
            double basePrice = rs.getDouble("base_price_per_kwh");

            int durationMinutes = (int) Math.ceil((requiredKwh / powerKw) * 60);
            if (durationMinutes < 15) durationMinutes = 15;

            double liveRate = stationService.calculateDynamicPrice(stationId, basePrice);
            double estimatedAmount = Math.round((requiredKwh * liveRate) * 100.0) / 100.0;

            PreparedStatement walletStmt = conn.prepareStatement("SELECT wallet_balance FROM users WHERE id = ?");
            walletStmt.setInt(1, userId);
            ResultSet walletRs = walletStmt.executeQuery();
            if (walletRs.next() && walletRs.getDouble("wallet_balance") < estimatedAmount) {
                conn.rollback();
                return String.format("Insufficient Wallet Balance! Required: Rs.%.2f", estimatedAmount);
            }

            // Generate Random 4-Digit Charger Unlock PIN (1000 - 9999)
            String pinCode = String.valueOf(1000 + new java.util.Random().nextInt(9000));

            LocalDateTime startTime = LocalDateTime.now();
            LocalDateTime endTime = startTime.plusMinutes(durationMinutes);

            String bookSql = "INSERT INTO bookings (user_id, charger_id, start_time, end_time, locked_price, total_amount, status, pin_code) " +
                    "VALUES (?, ?, ?, ?, ?, ?, 'RESERVED', ?)";
            PreparedStatement bookStmt = conn.prepareStatement(bookSql);
            bookStmt.setInt(1, userId);
            bookStmt.setInt(2, chargerId);
            bookStmt.setTimestamp(3, Timestamp.valueOf(startTime));
            bookStmt.setTimestamp(4, Timestamp.valueOf(endTime));
            bookStmt.setDouble(5, liveRate);
            bookStmt.setDouble(6, estimatedAmount);
            bookStmt.setString(7, pinCode);
            bookStmt.executeUpdate();

            PreparedStatement updateCharger = conn.prepareStatement("UPDATE chargers SET status = 'BUSY' WHERE id = ?");
            updateCharger.setInt(1, chargerId);
            updateCharger.executeUpdate();

            conn.commit();
            return "Slot Reserved! Your Charger Unlock PIN is: " + pinCode + " (Check-in within 15 mins)";

        } catch (SQLException e) {
            try { if (conn != null) conn.rollback(); } catch (SQLException ex) { ex.printStackTrace(); }
            return "Booking Failed: " + e.getMessage();
        } finally {
            try { if (conn != null) conn.setAutoCommit(true); conn.close(); } catch (SQLException e) { e.printStackTrace(); }
        }
    }

    // 3. View My Bookings (Console)
    public void viewMyBookings(int userId) {
        String sql = "SELECT b.id, s.name AS station_name, c.connector_type, b.locked_price, b.total_amount, b.status " +
                "FROM bookings b JOIN chargers c ON b.charger_id = c.id JOIN stations s ON c.station_id = s.id " +
                "WHERE b.user_id = ? ORDER BY b.id DESC";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setInt(1, userId);
            ResultSet rs = pstmt.executeQuery();
            while (rs.next()) {
                System.out.printf("Booking #%d | %s (%s) | Rate: Rs.%.2f | Est: Rs.%.2f | Status: %s\n",
                        rs.getInt("id"), rs.getString("station_name"), rs.getString("connector_type"),
                        rs.getDouble("locked_price"), rs.getDouble("total_amount"), rs.getString("status"));
            }
        } catch (SQLException e) {
            System.out.println("Error fetching bookings: " + e.getMessage());
        }
    }

    // 4. Check-In at Charging Station (With 4-Digit PIN Verification & Double Check-In Block!)
    public String checkInBooking(int userId, int bookingId, String enteredPin) {
        String checkSql = "SELECT status, pin_code FROM bookings WHERE id = ? AND user_id = ?";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement checkStmt = conn.prepareStatement(checkSql)) {
            checkStmt.setInt(1, bookingId);
            checkStmt.setInt(2, userId);
            ResultSet rs = checkStmt.executeQuery();

            if (!rs.next()) {
                return "Error: Booking ID not found!";
            }

            String currentStatus = rs.getString("status");
            String actualPin = rs.getString("pin_code");

            if ("CHECKED_IN".equalsIgnoreCase(currentStatus)) {
                return "Blocked: Double Check-In prevented! Charging is already active.";
            }
            if (!"RESERVED".equalsIgnoreCase(currentStatus)) {
                return "Error: Cannot check-in. Booking status is " + currentStatus;
            }
            if (actualPin != null && !actualPin.equals(enteredPin)) {
                return "Access Denied: Invalid 4-Digit Charger PIN! Gun remains locked.";
            }

            PreparedStatement updateStmt = conn.prepareStatement(
                    "UPDATE bookings SET status = 'CHECKED_IN' WHERE id = ?");
            updateStmt.setInt(1, bookingId);
            updateStmt.executeUpdate();
            return "PIN Verified! Charger Unlocked & Charging Started for Booking #" + bookingId;

        } catch (SQLException e) {
            return "Check-In Error: " + e.getMessage();
        }
    }

    // 4B. Pre-Cancel Booking (Before Check-In -> Rs.20 Fee & Free Charger)
    public String preCancelBooking(int userId, int bookingId) {
        Connection conn = null;
        try {
            conn = DBConnection.getConnection();
            conn.setAutoCommit(false);

            String sql = "SELECT charger_id, status FROM bookings WHERE id = ? AND user_id = ? FOR UPDATE";
            PreparedStatement ps = conn.prepareStatement(sql);
            ps.setInt(1, bookingId);
            ps.setInt(2, userId);
            ResultSet rs = ps.executeQuery();

            if (!rs.next()) {
                conn.rollback();
                return "Error: Booking not found!";
            }

            String status = rs.getString("status");
            if (!"RESERVED".equalsIgnoreCase(status)) {
                conn.rollback();
                return "Blocked: Pre-cancel allowed only before Check-In! (Current: " + status + ")";
            }

            int chargerId = rs.getInt("charger_id");

            PreparedStatement cancelBook = conn.prepareStatement(
                    "UPDATE bookings SET status = 'CANCELLED', total_amount = 20.0 WHERE id = ?");
            cancelBook.setInt(1, bookingId);
            cancelBook.executeUpdate();

            PreparedStatement deductFee = conn.prepareStatement(
                    "UPDATE users SET wallet_balance = wallet_balance - 20.0 WHERE id = ?");
            deductFee.setInt(1, userId);
            deductFee.executeUpdate();

            PreparedStatement freeCharger = conn.prepareStatement(
                    "UPDATE chargers SET status = 'AVAILABLE' WHERE id = ?");
            freeCharger.setInt(1, chargerId);
            freeCharger.executeUpdate();

            conn.commit();
            return "Booking #" + bookingId + " Pre-Cancelled! Rs.20 fee deducted & Charger freed.";

        } catch (SQLException e) {
            try { if (conn != null) conn.rollback(); } catch (SQLException ex) { ex.printStackTrace(); }
            return "Cancel Error: " + e.getMessage();
        } finally {
            try { if (conn != null) conn.setAutoCommit(true); conn.close(); } catch (SQLException e) { e.printStackTrace(); }
        }
    }

    // 5. Complete Charging, Deduct Wallet & Free Charger
    public void completeCharging(int userId, int bookingId, double actualUnitsConsumed) {
        Connection conn = null;
        try {
            conn = DBConnection.getConnection();
            conn.setAutoCommit(false);
            String fetchSql = "SELECT charger_id, locked_price, status FROM bookings WHERE id = ? AND user_id = ? FOR UPDATE";
            PreparedStatement fetchStmt = conn.prepareStatement(fetchSql);
            fetchStmt.setInt(1, bookingId);
            fetchStmt.setInt(2, userId);
            ResultSet rs = fetchStmt.executeQuery();
            if (!rs.next() || !"CHECKED_IN".equalsIgnoreCase(rs.getString("status"))) {
                System.out.println("Error: Please Check-In first before completing charging!");
                conn.rollback();
                return;
            }
            int chargerId = rs.getInt("charger_id");
            double lockedPrice = rs.getDouble("locked_price");
            double finalBill = Math.round((actualUnitsConsumed * lockedPrice) * 100.0) / 100.0;
            PreparedStatement updateBook = conn.prepareStatement(
                    "UPDATE bookings SET status = 'COMPLETED', total_amount = ?, end_time = NOW() WHERE id = ?");
            updateBook.setDouble(1, finalBill);
            updateBook.setInt(2, bookingId);
            updateBook.executeUpdate();
            PreparedStatement deductWallet = conn.prepareStatement(
                    "UPDATE users SET wallet_balance = wallet_balance - ? WHERE id = ?");
            deductWallet.setDouble(1, finalBill);
            deductWallet.setInt(2, userId);
            deductWallet.executeUpdate();
            PreparedStatement freeCharger = conn.prepareStatement(
                    "UPDATE chargers SET status = 'AVAILABLE' WHERE id = ?");
            freeCharger.setInt(1, chargerId);
            freeCharger.executeUpdate();
            conn.commit();
            System.out.println("=== CHARGING COMPLETED === Final Bill: Rs." + finalBill);
        } catch (SQLException e) {
            try { if (conn != null) conn.rollback(); } catch (SQLException ex) { ex.printStackTrace(); }
            System.out.println("Completion Error: " + e.getMessage());
        } finally {
            try { if (conn != null) conn.setAutoCommit(true); conn.close(); } catch (SQLException e) { e.printStackTrace(); }
        }
    }
    // 6. Auto-Cancel No-Show Bookings (>15 mins late) & Apply Rs.50 Penalty
    public void autoCancelExpiredBookings() {
        String findExpired = "SELECT id, user_id, charger_id FROM bookings " +
                "WHERE status = 'RESERVED' AND TIMESTAMPDIFF(MINUTE, start_time, NOW()) > 15";
        try (Connection conn = DBConnection.getConnection();
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(findExpired)) {
            int count = 0;
            while (rs.next()) {
                int bookingId = rs.getInt("id");
                int userId = rs.getInt("user_id");
                int chargerId = rs.getInt("charger_id");
                conn.createStatement().executeUpdate("UPDATE bookings SET status = 'CANCELLED', total_amount = 50.0 WHERE id = " + bookingId);
                conn.createStatement().executeUpdate("UPDATE users SET wallet_balance = wallet_balance - 50.0 WHERE id = " + userId);
                conn.createStatement().executeUpdate("UPDATE chargers SET status = 'AVAILABLE' WHERE id = " + chargerId);
                count++;
            }
            if (count > 0) {
                System.out.println("[AUTO-CLEANUP] Cancelled " + count + " expired (>15m) booking(s) & applied Rs.50 penalty.");
            }
        } catch (SQLException e) {
            System.out.println("Auto-Cancel Error: " + e.getMessage());
        }
    }
}

