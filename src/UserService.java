import java.sql.*;

public class UserService {

    // 1. Register New User or Station Owner
    public boolean registerUser(String name, String email, String password, String role) {
        String sql = "INSERT INTO users (name, email, password, role, wallet_balance) VALUES (?, ?, ?, ?, 500.0)";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setString(1, name);
            pstmt.setString(2, email);
            pstmt.setString(3, password);
            pstmt.setString(4, role.toUpperCase());
            pstmt.executeUpdate();
            System.out.println("Registration Successful! Rs.500 Welcome Bonus added.");
            return true;
        } catch (SQLIntegrityConstraintViolationException e) {
            System.out.println("Error: This email is already registered!");
        } catch (SQLException e) {
            System.out.println("Database Error: " + e.getMessage());
        }
        return false;
    }

    // 2. Login User & Return User ID (returns -1 if invalid)
    public int loginUser(String email, String password) {
        String sql = "SELECT id, name, role, wallet_balance FROM users WHERE email = ? AND password = ?";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setString(1, email);
            pstmt.setString(2, password);
            ResultSet rs = pstmt.executeQuery();

            if (rs.next()) {
                int userId = rs.getInt("id");
                String name = rs.getString("name");
                String role = rs.getString("role");
                double balance = rs.getDouble("wallet_balance");
                System.out.println("\nWelcome, " + name + " (" + role + ")! Wallet Balance: Rs." + balance);
                return userId;
            } else {
                System.out.println("Invalid Email or Password!");
            }
        } catch (SQLException e) {
            System.out.println("Login Error: " + e.getMessage());
        }
        return -1;
    }
}
