
import com.sun.net.httpserver.HttpServer;
import com.sun.net.httpserver.HttpExchange;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.sql.*;
import java.util.*;

public class MedStockServer {

    private static final String DB_URL = "jdbc:sqlite:medstock.db";

    public static void main(String[] args) {
        try {
            Class.forName("org.sqlite.JDBC");

            createTables();

            HttpServer server = HttpServer.create(
                    new InetSocketAddress("localhost", 8080), 0);

            server.createContext("/api/medicines", MedStockServer::medicines);
            server.createContext("/api/reminders", MedStockServer::reminders);
            server.createContext("/api/doctors", MedStockServer::doctors);
            server.createContext("/api/appointments", MedStockServer::appointments);
            server.createContext("/api/health", exchange ->
                    send(exchange, 200,
                            "{\"message\":\"Server is running\"}"));

            server.start();

            System.out.println("MedStock Website Server Started!");
            System.out.println("Open your website at http://localhost:8080");

        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private static Connection connect() throws SQLException {
        return DriverManager.getConnection(DB_URL);
    }

    private static void createTables() throws SQLException {
        try (Connection con = connect();
             Statement st = con.createStatement()) {

            st.execute("CREATE TABLE IF NOT EXISTS medicines (" +
                    "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                    "name TEXT NOT NULL," +
                    "quantity INTEGER NOT NULL," +
                    "expiry TEXT NOT NULL," +
                    "reminder TEXT)");

            st.execute("CREATE TABLE IF NOT EXISTS doctors (" +
                    "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                    "name TEXT NOT NULL," +
                    "specialization TEXT NOT NULL)");


            st.execute("CREATE TABLE IF NOT EXISTS appointments (" +
                    "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                    "patient TEXT NOT NULL," +
                    "doctor_id INTEGER NOT NULL," +
                    "date TEXT NOT NULL," +
                    "time TEXT NOT NULL," +
                    "status TEXT NOT NULL DEFAULT 'Booked'," +
                    "appointment_type TEXT NOT NULL DEFAULT 'Offline')");
            try {
                st.execute("ALTER TABLE appointments ADD COLUMN appointment_type TEXT NOT NULL DEFAULT 'Offline'");
            } catch (SQLException e) {
                // Column already exists
            }

        }
    }

    private static boolean handleOptions(HttpExchange ex)
            throws IOException {

        if (ex.getRequestMethod().equalsIgnoreCase("OPTIONS")) {
            send(ex, 204, "");
            return true;
        }

        return false;
    }

    private static void medicines(HttpExchange ex) throws IOException {
        if (handleOptions(ex)) return;

        try (Connection con = connect()) {
            String method = ex.getRequestMethod();

            if (method.equals("GET")) {
                StringBuilder json = new StringBuilder("[");
                Statement st = con.createStatement();
                ResultSet rs = st.executeQuery(
                        "SELECT * FROM medicines ORDER BY id");

                boolean first = true;

                while (rs.next()) {
                    if (!first) json.append(",");
                    first = false;

                    json.append("{")
                            .append("\"id\":").append(rs.getInt("id")).append(",")
                            .append("\"name\":").append(quote(rs.getString("name"))).append(",")
                            .append("\"quantity\":").append(rs.getInt("quantity")).append(",")
                            .append("\"expiry\":").append(quote(rs.getString("expiry"))).append(",")
                            .append("\"reminder\":").append(quote(rs.getString("reminder")))
                            .append("}");
                }

                json.append("]");
                send(ex, 200, json.toString());

            } else if (method.equals("POST")) {
                Map<String, String> data = getData(ex);




                // USE MEDICINE - REDUCE STOCK
                if ("use".equals(data.get("action"))) {

                    try {
                        int id = Integer.parseInt(data.get("id"));
                        int usedQuantity = Integer.parseInt(data.get("usedQuantity"));

                        if (usedQuantity <= 0) {
                            send(ex, 400,
                                    "{\"error\":\"Enter a valid used quantity\"}");
                            return;
                        }

                        String sql = "UPDATE medicines " +
                                "SET quantity = quantity - ? " +
                                "WHERE id = ? AND quantity >= ?";

                        try (PreparedStatement ps = con.prepareStatement(sql)) {
                            ps.setInt(1, usedQuantity);
                            ps.setInt(2, id);
                            ps.setInt(3, usedQuantity);

                            int updated = ps.executeUpdate();

                            if (updated == 0) {
                                try (PreparedStatement check = con.prepareStatement(
                                        "SELECT quantity FROM medicines WHERE id=?")) {

                                    check.setInt(1, id);
                                    ResultSet rs = check.executeQuery();

                                    if (!rs.next()) {
                                        send(ex, 404,
                                                "{\"error\":\"Medicine not found\"}");
                                    } else {
                                        send(ex, 409,
                                                "{\"error\":\"Insufficient medicine stock\"}");
                                    }
                                }
                                return;
                            }
                        }

                        send(ex, 200,
                                "{\"message\":\"Medicine stock updated successfully\"}");
                        return;

                    } catch (NumberFormatException e) {
                        send(ex, 400,
                                "{\"error\":\"Invalid medicine quantity\"}");
                        return;
                    }
                }

                // EXISTING ADD MEDICINE OPERATION
                String sql = "INSERT INTO medicines(name, quantity, expiry, reminder) " +
                        "VALUES(?,?,?,?)";

                try (PreparedStatement ps = con.prepareStatement(sql)) {
                    ps.setString(1, data.get("name"));
                    ps.setInt(2, Integer.parseInt(data.get("quantity")));
                    ps.setString(3, data.get("expiry"));
                    ps.setString(4, data.getOrDefault("reminder", ""));
                    ps.executeUpdate();
                }

                send(ex, 200,
                        "{\"message\":\"Medicine added successfully\"}");

            } else if (method.equals("DELETE")) {
                Map<String, String> data = getData(ex);
                int id = Integer.parseInt(data.get("id"));

                try (PreparedStatement ps =
                             con.prepareStatement(
                                     "DELETE FROM medicines WHERE id=?")) {
                    ps.setInt(1, id);
                    ps.executeUpdate();
                }

                send(ex, 200, "{\"message\":\"Medicine deleted\"}");

            } else {
                send(ex, 405,
                        "{\"error\":\"Method not allowed\"}");
            }

        } catch (Exception e) {
            e.printStackTrace();
            send(ex, 500,
                    "{\"error\":\"Medicine operation failed\"}");
        }
    }

    // Save and load medicine reminders
    private static void reminders(HttpExchange ex) throws IOException {
        if (handleOptions(ex)) return;

        try (Connection con = connect()) {
            String method = ex.getRequestMethod();

            if (method.equals("GET")) {
                StringBuilder json = new StringBuilder("[");
                String sql = "SELECT id,name,reminder FROM medicines " +
                        "WHERE reminder IS NOT NULL AND reminder<>'' ORDER BY id";

                try (Statement st = con.createStatement();
                     ResultSet rs = st.executeQuery(sql)) {

                    boolean first = true;

                    while (rs.next()) {
                        if (!first) json.append(",");
                        first = false;

                        json.append("{")
                                .append("\"id\":").append(rs.getInt("id")).append(",")
                                .append("\"name\":").append(quote(rs.getString("name"))).append(",")
                                .append("\"time\":").append(quote(rs.getString("reminder")))
                                .append("}");
                    }
                }

                json.append("]");
                send(ex, 200, json.toString());

            } else if (method.equals("POST")) {
                Map<String, String> data = getData(ex);

                int id = Integer.parseInt(data.get("id"));
                String time = data.get("time");

                java.time.LocalTime.parse(time);

                try (PreparedStatement ps = con.prepareStatement(
                        "UPDATE medicines SET reminder=? WHERE id=?")) {

                    ps.setString(1, time);
                    ps.setInt(2, id);

                    int updated = ps.executeUpdate();

                    if (updated == 0) {
                        send(ex, 404,
                                "{\"error\":\"Medicine not found\"}");
                        return;
                    }
                }

                send(ex, 200,
                        "{\"message\":\"Reminder saved successfully\"}");

            } else {
                send(ex, 405,
                        "{\"error\":\"Method not allowed\"}");
            }

        } catch (Exception e) {
            e.printStackTrace();
            send(ex, 500,
                    "{\"error\":\"Reminder operation failed\"}");
        }
    }

    private static void doctors(HttpExchange ex) throws IOException {
        if (handleOptions(ex)) return;

        try (Connection con = connect()) {
            StringBuilder json = new StringBuilder("[");
            Statement st = con.createStatement();
            ResultSet rs = st.executeQuery("SELECT * FROM doctors ORDER BY id");

            boolean first = true;

            while (rs.next()) {
                if (!first) json.append(",");
                first = false;

                json.append("{")
                        .append("\"id\":").append(rs.getInt("id")).append(",")
                        .append("\"name\":").append(quote(rs.getString("name"))).append(",")
                        .append("\"specialization\":").append(quote(rs.getString("specialization")))
                        .append("}");
            }

            json.append("]");
            send(ex, 200, json.toString());

        } catch (Exception e) {
            e.printStackTrace();
            send(ex, 500,
                    "{\"error\":\"Could not load doctors\"}");
        }
    }

    private static void appointments(HttpExchange ex) throws IOException {
        if (handleOptions(ex)) return;

        try (Connection con = connect()) {
            String method = ex.getRequestMethod();

            if (method.equals("GET")) {
                StringBuilder json = new StringBuilder("[");

                String sql = "SELECT a.*, d.name AS doctor_name " +
                        "FROM appointments a LEFT JOIN doctors d " +
                        "ON a.doctor_id = d.id ORDER BY a.id";

                Statement st = con.createStatement();
                ResultSet rs = st.executeQuery(sql);

                boolean first = true;

                while (rs.next()) {
                    if (!first) json.append(",");
                    first = false;

                    json.append("{")
                            .append("\"id\":").append(rs.getInt("id")).append(",")
                            .append("\"patient\":").append(quote(rs.getString("patient"))).append(",")
                            .append("\"doctor_id\":").append(rs.getInt("doctor_id")).append(",")
                            .append("\"doctor_name\":").append(quote(rs.getString("doctor_name"))).append(",")
                            .append("\"date\":").append(quote(rs.getString("date"))).append(",")
                            .append("\"time\":").append(quote(rs.getString("time"))).append(",")
                            .append("\"status\":").append(quote(rs.getString("status"))).append(",")
                            .append("\"appointment_type\":").append(quote(rs.getString("appointment_type")))
                            .append("}");
                }

                json.append("]");
                send(ex, 200, json.toString());

            } else if (method.equals("POST")) {
                Map<String, String> data = getData(ex);

                String sql = "INSERT INTO appointments " +
                        "(patient, doctor_id, date, time, appointment_type) " +
                        "VALUES(?,?,?,?,?)";

                try (PreparedStatement ps = con.prepareStatement(sql)) {
                    ps.setString(1, data.get("patient"));
                    ps.setInt(2, Integer.parseInt(data.get("doctor_id")));
                    ps.setString(3, data.get("date"));
                    ps.setString(4, data.get("time"));
                    ps.setString(5, data.get("appointment_type"));
                    ps.executeUpdate();
                }

                send(ex, 200,
                        "{\"message\":\"Appointment booked successfully\"}");

            } else {
                send(ex, 405,
                        "{\"error\":\"Method not allowed\"}");
            }

        } catch (Exception e) {
            e.printStackTrace();
            send(ex, 500,
                    "{\"error\":\"Appointment operation failed\"}");
        }
    }

    private static Map<String, String> getData(HttpExchange ex)
            throws IOException {

        String query = ex.getRequestURI().getRawQuery();

        if (ex.getRequestMethod().equals("POST") ||
                ex.getRequestMethod().equals("DELETE")) {
            query = new String(
                    ex.getRequestBody().readAllBytes(),
                    StandardCharsets.UTF_8);
        }

        Map<String, String> data = new HashMap<>();

        if (query != null) {
            for (String pair : query.split("&")) {
                String[] parts = pair.split("=", 2);

                String key = URLDecoder.decode(parts[0], "UTF-8");
                String value = parts.length > 1
                        ? URLDecoder.decode(parts[1], "UTF-8") : "";

                data.put(key, value);
            }
        }

        return data;
    }

    private static String quote(String value) {
        if (value == null) return "null";

        return "\"" + value
                .replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "\\r")
                .replace("\t", "\\t")
                + "\"";
    }

    private static void send(HttpExchange ex, int status, String response)
            throws IOException {

        ex.getResponseHeaders().set(
                "Content-Type", "application/json; charset=UTF-8");

        ex.getResponseHeaders().set(
                "Access-Control-Allow-Origin", "*");

        ex.getResponseHeaders().set(
                "Access-Control-Allow-Methods",
                "GET, POST, DELETE, OPTIONS");

        ex.getResponseHeaders().set(
                "Access-Control-Allow-Headers",
                "Content-Type");

        byte[] bytes = response.getBytes(StandardCharsets.UTF_8);

        if (status == 204) {
            ex.sendResponseHeaders(status, -1);
            ex.close();
            return;
        }

        ex.sendResponseHeaders(status, bytes.length);

        try (OutputStream os = ex.getResponseBody()) {
            os.write(bytes);
        }
    }
}
