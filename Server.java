import com.sun.net.httpserver.*;
import java.io.*;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.sql.*;
import java.util.*;

public class Server {

    static Connection conn;

    public static void main(String[] args) throws Exception {

        // Connect to DB
        conn = DriverManager.getConnection("jdbc:sqlite:students.db");
        initDB();

        // Start server
        HttpServer server = HttpServer.create(new InetSocketAddress(3000), 0);

        // Serve frontend
        server.createContext("/", new FrontendHandler());

        // Serve API
        server.createContext("/students", new StudentHandler());

        server.setExecutor(null);
        server.start();
        System.out.println("Server running at http://localhost:3000");
    }

    static void initDB() throws Exception {
        String sql = "CREATE TABLE IF NOT EXISTS students (" +
                "roll INTEGER PRIMARY KEY," +
                "name TEXT," +
                "course TEXT)";
        conn.createStatement().execute(sql);
    }

    // -------------------------------
    // FRONTEND HANDLER
    // -------------------------------
    static class FrontendHandler implements HttpHandler {
        public void handle(HttpExchange ex) throws IOException {
            String filePath = "public/index.html";

            if (!Files.exists(Paths.get(filePath))) {
                String msg = "index.html not found in /public folder";
                ex.sendResponseHeaders(404, msg.length());
                ex.getResponseBody().write(msg.getBytes());
                ex.close();
                return;
            }

            byte[] bytes = Files.readAllBytes(Paths.get(filePath));
            ex.getResponseHeaders().set("Content-Type", "text/html");
            ex.sendResponseHeaders(200, bytes.length);
            ex.getResponseBody().write(bytes);
            ex.close();
        }
    }

    // -------------------------------
    // API HANDLER
    // -------------------------------
    static class StudentHandler implements HttpHandler {
        public void handle(HttpExchange ex) throws IOException {
            try {
                String method = ex.getRequestMethod();
                String uri = ex.getRequestURI().getPath();
                String[] parts = uri.split("/");

                // GET /students
                if (method.equals("GET") && parts.length == 2) {
                    send(ex, 200, getAllStudents());
                    return;
                }

                // GET /students/{roll}
                if (method.equals("GET") && parts.length == 3) {
                    int roll = Integer.parseInt(parts[2]);
                    send(ex, 200, getStudent(roll));
                    return;
                }

                // POST /students
                if (method.equals("POST")) {
                    String body = new String(ex.getRequestBody().readAllBytes());
                    Map<String, String> map = parseJson(body);
                    addStudent(
                        Integer.parseInt(map.get("roll")),
                        map.get("name"),
                        map.get("course")
                    );
                    send(ex, 201, "{\"status\":\"added\"}");
                    return;
                }

                // DELETE /students/{roll}
                if (method.equals("DELETE") && parts.length == 3) {
                    int roll = Integer.parseInt(parts[2]);
                    deleteStudent(roll);
                    send(ex, 200, "{\"status\":\"deleted\"}");
                    return;
                }

                send(ex, 404, "{\"error\":\"api not found\"}");

            } catch (Exception e) {
                send(ex, 500, "{\"error\":\"" + e.getMessage() + "\"}");
            }
        }
    }

    // -------------------------------
    // DATABASE OPERATIONS
    // -------------------------------
    static String getAllStudents() throws Exception {
        StringBuilder sb = new StringBuilder("[");
        ResultSet rs = conn.createStatement().executeQuery("SELECT * FROM students");

        while (rs.next()) {
            sb.append("{")
              .append("\"roll\":").append(rs.getInt("roll")).append(",")
              .append("\"name\":\"").append(rs.getString("name")).append("\",")
              .append("\"course\":\"").append(rs.getString("course")).append("\"")
              .append("},");
        }

        if (sb.charAt(sb.length() - 1) == ',')
            sb.deleteCharAt(sb.length() - 1);

        sb.append("]");
        return sb.toString();
    }

    static String getStudent(int roll) throws Exception {
        PreparedStatement ps = conn.prepareStatement("SELECT * FROM students WHERE roll=?");
        ps.setInt(1, roll);
        ResultSet rs = ps.executeQuery();

        if (!rs.next()) return "{}";

        return "{"
                + "\"roll\":" + rs.getInt("roll") + ","
                + "\"name\":\"" + rs.getString("name") + "\","
                + "\"course\":\"" + rs.getString("course") + "\""
                + "}";
    }

    static void addStudent(int roll, String name, String course) throws Exception {
        PreparedStatement ps = conn.prepareStatement("INSERT INTO students VALUES(?,?,?)");
        ps.setInt(1, roll);
        ps.setString(2, name);
        ps.setString(3, course);
        ps.executeUpdate();
    }

    static void deleteStudent(int roll) throws Exception {
        PreparedStatement ps = conn.prepareStatement("DELETE FROM students WHERE roll=?");
        ps.setInt(1, roll);
        ps.executeUpdate();
    }

    // Very simple JSON parser for POST data
    static Map<String,String> parseJson(String json) {
        json = json.replace("{","").replace("}","").replace("\"","");
        String[] fields = json.split(",");
        Map<String,String> map = new HashMap<>();
        for (String f : fields) {
            String[] kv = f.split(":");
            map.put(kv[0], kv[1]);
        }
        return map;
    }

    static void send(HttpExchange ex, int status, String response) throws IOException {
        ex.getResponseHeaders().set("Content-Type", "application/json");
        ex.sendResponseHeaders(status, response.length());
        ex.getResponseBody().write(response.getBytes());
        ex.close();
    }
}
