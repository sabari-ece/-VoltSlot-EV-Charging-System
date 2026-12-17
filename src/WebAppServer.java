import com.sun.net.httpserver.HttpServer;
import com.sun.net.httpserver.HttpExchange;
import java.io.*;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.*;
import java.util.HashMap;
import java.util.Map;

public class WebAppServer {

    private static final UserService userService = new UserService();
    private static final StationService stationService = new StationService();
    private static final BookingService bookingService = new BookingService();

    public static void startServer() throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress(8080), 0);

        // 1. Load index.html cleanly
        server.createContext("/", exchange -> {
            Path htmlPath = Files.exists(Path.of("index.html")) ? Path.of("index.html") : Path.of("src/index.html");
            String html = Files.readString(htmlPath, StandardCharsets.UTF_8);
            sendResponse(exchange, html, "text/html");
        });

        // 2. Login & Register API
        server.createContext("/api/auth", exchange -> {
            Map<String, String> p = parseQuery(exchange.getRequestURI().getQuery());
            String action = p.get("action");

            if ("register".equals(action)) {
                boolean ok = userService.registerUser(p.get("name"), p.get("email"), p.get("pass"), p.get("role"));
                sendResponse(exchange, "{\"success\":" + ok + ",\"message\":\"" + (ok ? "Registered! Please Login." : "Email already exists!") + "\"}", "application/json");
            } else {
                String sql = "SELECT id, name, role, wallet_balance FROM users WHERE email = ? AND password = ?";
                try (Connection conn = DBConnection.getConnection();
                     PreparedStatement ps = conn.prepareStatement(sql)) {
                    ps.setString(1, p.get("email"));
                    ps.setString(2, p.get("pass"));
                    ResultSet rs = ps.executeQuery();
                    if (rs.next()) {
                        String json = String.format("{\"success\":true,\"id\":%d,\"name\":\"%s\",\"role\":\"%s\",\"wallet\":%.2f}",
                                rs.getInt("id"), rs.getString("name"), rs.getString("role"), rs.getDouble("wallet_balance"));
                        sendResponse(exchange, json, "application/json");
                    } else {
                        sendResponse(exchange, "{\"success\":false,\"message\":\"Invalid Email or Password!\"}", "application/json");
                    }
                } catch (Exception e) {
                    sendResponse(exchange, "{\"success\":false,\"message\":\"DB Error\"}", "application/json");
                }
            }
        });

        // 3. Get User Wallet & Owner Analytics
        server.createContext("/api/dashboard", exchange -> {
            Map<String, String> p = parseQuery(exchange.getRequestURI().getQuery());
            int userId = Integer.parseInt(p.get("userId"));
            try (Connection conn = DBConnection.getConnection()) {
                PreparedStatement ps = conn.prepareStatement("SELECT wallet_balance FROM users WHERE id = ?");
                ps.setInt(1, userId);
                ResultSet rs = ps.executeQuery();
                double wallet = rs.next() ? rs.getDouble("wallet_balance") : 0.0;

                Statement st = conn.createStatement();
                ResultSet revRs = st.executeQuery("SELECT COUNT(*) AS cnt, COALESCE(SUM(total_amount),0) AS rev FROM bookings WHERE status='COMPLETED'");
                int completed = 0;
                double revenue = 0;
                if (revRs.next()) {
                    completed = revRs.getInt("cnt");
                    revenue = revRs.getDouble("rev");
                }
                sendResponse(exchange, String.format("{\"wallet\":%.2f,\"completed\":%d,\"revenue\":%.2f}", wallet, completed, revenue), "application/json");
            } catch (Exception e) {
                sendResponse(exchange, "{\"wallet\":0,\"completed\":0,\"revenue\":0}", "application/json");
            }
        });

        // 4. Get Stations & Chargers
        server.createContext("/api/stations", exchange -> {
            StringBuilder json = new StringBuilder("[");
            String sql = "SELECT s.id, s.name, s.location, s.base_price_per_kwh, " +
                    "c.id AS charger_id, c.connector_type, c.power_kw, c.status " +
                    "FROM stations s LEFT JOIN chargers c ON s.id = c.station_id";
            try (Connection conn = DBConnection.getConnection();
                 Statement stmt = conn.createStatement();
                 ResultSet rs = stmt.executeQuery(sql)) {
                boolean first = true;
                while (rs.next()) {
                    if (!first) json.append(",");
                    int stId = rs.getInt("id");
                    double base = rs.getDouble("base_price_per_kwh");
                    double live = stationService.calculateDynamicPrice(stId, base);
                    json.append(String.format(
                            "{\"stationId\":%d,\"name\":\"%s\",\"location\":\"%s\",\"basePrice\":%.2f,\"livePrice\":%.2f,\"chargerId\":%d,\"type\":\"%s\",\"power\":%.1f,\"status\":\"%s\"}",
                            stId, rs.getString("name"), rs.getString("location"), base, live,
                            rs.getInt("charger_id"), rs.getString("connector_type"),
                            rs.getDouble("power_kw"), rs.getString("status")
                    ));
                    first = false;
                }
            } catch (Exception e) { e.printStackTrace(); }
            json.append("]");
            sendResponse(exchange, json.toString(), "application/json");
        });

        // 5. Owner: Add Station or Charger
        server.createContext("/api/owner", exchange -> {
            Map<String, String> p = parseQuery(exchange.getRequestURI().getQuery());
            if ("station".equals(p.get("type"))) {
                stationService.addStation(p.get("name"), p.get("loc"), Double.parseDouble(p.get("price")));
                sendResponse(exchange, "{\"message\":\"Station Added!\"}", "application/json");
            } else {
                stationService.addCharger(Integer.parseInt(p.get("stationId")), p.get("connector"), Double.parseDouble(p.get("kw")));
                sendResponse(exchange, "{\"message\":\"Charger Added!\"}", "application/json");
            }
        });

        // 6. User Bookings: Reserve (with PIN), Check-In (PIN Verify), Pre-Cancel, Auto-Cancel, Complete, List
        server.createContext("/api/bookings", exchange -> {
            Map<String, String> p = parseQuery(exchange.getRequestURI().getQuery());
            String action = p.get("action");
            int userId = Integer.parseInt(p.get("userId"));

            if ("reserve".equals(action)) {
                String msg = bookingService.reserveSlot(userId, Integer.parseInt(p.get("chargerId")), Double.parseDouble(p.get("kwh")));
                sendResponse(exchange, "{\"message\":\"" + msg + "\"}", "application/json");
            } else if ("checkin".equals(action)) {
                String pin = p.getOrDefault("pin", "");
                String msg = bookingService.checkInBooking(userId, Integer.parseInt(p.get("bookingId")), pin);
                sendResponse(exchange, "{\"message\":\"" + msg + "\"}", "application/json");
            } else if ("precancel".equals(action)) {
                String msg = bookingService.preCancelBooking(userId, Integer.parseInt(p.get("bookingId")));
                sendResponse(exchange, "{\"message\":\"" + msg + "\"}", "application/json");
            } else if ("autocancel".equals(action)) {
                bookingService.autoCancelExpiredBookings();
                sendResponse(exchange, "{\"message\":\"15-Min Timer Expired! Slot Auto-Cancelled.\"}", "application/json");
            } else if ("complete".equals(action)) {
                bookingService.completeCharging(userId, Integer.parseInt(p.get("bookingId")), Double.parseDouble(p.get("kwh")));
                sendResponse(exchange, "{\"message\":\"Charging Completed & Wallet Updated!\"}", "application/json");
            } else {
                StringBuilder json = new StringBuilder("[");
                String sql = "SELECT b.id, s.name, c.connector_type, b.start_time, b.locked_price, b.total_amount, b.status, COALESCE(b.pin_code,'0000') AS pin_code " +
                        "FROM bookings b JOIN chargers c ON b.charger_id = c.id JOIN stations s ON c.station_id = s.id " +
                        "WHERE b.user_id = ? ORDER BY b.id DESC";
                try (Connection conn = DBConnection.getConnection();
                     PreparedStatement ps = conn.prepareStatement(sql)) {
                    ps.setInt(1, userId);
                    ResultSet rs = ps.executeQuery();
                    boolean first = true;
                    while (rs.next()) {
                        if (!first) json.append(",");
                        long startMs = rs.getTimestamp("start_time").getTime();
                        json.append(String.format(
                                "{\"id\":%d,\"station\":\"%s\",\"type\":\"%s\",\"startMs\":%d,\"rate\":%.2f,\"amount\":%.2f,\"status\":\"%s\",\"pin\":\"%s\"}",
                                rs.getInt("id"), rs.getString("name"), rs.getString("connector_type"),
                                startMs, rs.getDouble("locked_price"), rs.getDouble("total_amount"),
                                rs.getString("status"), rs.getString("pin_code")
                        ));
                        first = false;
                    }
                } catch (Exception e) { e.printStackTrace(); }
                json.append("]");
                sendResponse(exchange, json.toString(), "application/json");
            }
        });
        server.setExecutor(null);
        server.start();
        System.out.println("\n🌐 FULL-STACK VOLTSLOT APP LIVE AT: http://localhost:8080");
    }
    private static Map<String, String> parseQuery(String query) {
        Map<String, String> map = new HashMap<>();
        if (query == null) return map;
        for (String param : query.split("&")) {
            String[] pair = param.split("=");
            if (pair.length > 1) {
                map.put(pair[0], URLDecoder.decode(pair[1], StandardCharsets.UTF_8));
            }
        }
        return map;
    }
    private static void sendResponse(HttpExchange exchange, String response, String contentType) throws IOException {
        byte[] bytes = response.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", contentType + "; charset=UTF-8");
        exchange.sendResponseHeaders(200, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }
}

