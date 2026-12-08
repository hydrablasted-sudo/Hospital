import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpCookie;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

interface Schedulable {
    String scheduleVisit();
}

abstract class StaffMember {
    private String name;

    public StaffMember(String name) {
        this.name = name;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public abstract String getRoleDescription();
}

class Doctor extends StaffMember implements Schedulable {
    private String specialization;

    public Doctor(String name, String specialization) {
        super(name);
        this.specialization = specialization;
    }

    public String getSpecialization() {
        return specialization;
    }

    @Override
    public String getRoleDescription() {
        return "Dr. " + getName() + " (" + specialization + ")";
    }

    @Override
    public String scheduleVisit() {
        return "Outpatient slot reserved with " + getRoleDescription();
    }
}

class QueueRequest {
    private final int queueNumber;
    private final String patientName;
    private final String doctor;
    private final String visitDate;
    private final String symptoms;

    public QueueRequest(int queueNumber, String patientName, String doctor, String visitDate, String symptoms) {
        this.queueNumber = queueNumber;
        this.patientName = patientName;
        this.doctor = doctor;
        this.visitDate = visitDate;
        this.symptoms = symptoms;
    }

    public int getQueueNumber() {
        return queueNumber;
    }

    public String getPatientName() {
        return patientName;
    }

    public String getDoctor() {
        return doctor;
    }

    public String getVisitDate() {
        return visitDate;
    }

    public String getSymptoms() {
        return symptoms;
    }
}

public class Hospital {
    private String hospitalName;
    private String patientName;
    private static int totalPatients = 0;

    private static final String ADMIN_USERNAME = "Doc Admin";
    private static final String ADMIN_PASSWORD = "Adminlogin123";
    private static final List<QueueRequest> patientQueue = new ArrayList<>();

    public Hospital() {
        this("Hospital", "Walk-in Patient");
    }

    public Hospital(String patientName) {
        this("Hospital", patientName);
    }

    public Hospital(String hospitalName, String patientName) {
        this.hospitalName = hospitalName;
        this.patientName = patientName;
        totalPatients++;
    }

    public String getHospitalName() {
        return hospitalName;
    }

    public void setHospitalName(String hospitalName) {
        this.hospitalName = hospitalName;
    }

    public String getPatientName() {
        return patientName;
    }

    public void setPatientName(String patientName) {
        this.patientName = patientName;
    }

    public static int getTotalPatients() {
        return totalPatients;
    }

    public String bookAppointment(String doctorName, String visitDate) {
        return hospitalName + " - " + patientName + ": scheduled with " + doctorName + " on " + visitDate;
    }

    public String bookAppointment(String doctorName, String visitDate, int queueNumber) {
        return hospitalName + " - " + patientName + ": scheduled with " + doctorName + " on " + visitDate + " (Queue #" + queueNumber + ")";
    }

    private static String escapeHtml(String text) {
        if (text == null) {
            return "";
        }
        return text
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;");
    }

    private static Map<String, String> parseFormData(String body) {
        Map<String, String> map = new HashMap<>();
        if (body == null || body.isEmpty()) {
            return map;
        }
        for (String pair : body.split("&")) {
            String[] parts = pair.split("=", 2);
            String key = URLDecoder.decode(parts[0], StandardCharsets.UTF_8);
            String value = parts.length > 1 ? URLDecoder.decode(parts[1], StandardCharsets.UTF_8) : "";
            map.put(key, value);
        }
        return map;
    }

    private static String getCookieValue(HttpExchange exchange, String targetName) {
        List<String> cookieHeaders = exchange.getRequestHeaders().get("Cookie");
        if (cookieHeaders == null) {
            return null;
        }
        for (String header : cookieHeaders) {
            for (String rawCookie : header.split(";")) {
                String trimmed = rawCookie.trim();
                if (trimmed.isEmpty()) {
                    continue;
                }
                List<HttpCookie> parsed = HttpCookie.parse(trimmed);
                for (HttpCookie c : parsed) {
                    if (targetName.equals(c.getName())) {
                        return c.getValue();
                    }
                }
            }
        }
        return null;
    }

    private static void redirect(HttpExchange exchange, String location) throws IOException {
        exchange.getResponseHeaders().set("Location", location);
        exchange.sendResponseHeaders(302, -1);
    }

    private static void sendResponse(HttpExchange exchange, int statusCode, String contentType, byte[] bytes) throws IOException {
        exchange.getResponseHeaders().set("Content-Type", contentType);
        exchange.sendResponseHeaders(statusCode, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }

    private static String renderRoleGatePage(String errorMessage) {
        String errorHtml = (errorMessage != null && !errorMessage.isEmpty())
            ? "<div class=\"error-box\">" + escapeHtml(errorMessage) + "</div>"
            : "";

        return """
            <!DOCTYPE html>
            <html lang="en">
            <head>
              <meta charset="UTF-8" />
              <meta name="viewport" content="width=device-width, initial-scale=1.0" />
              <title>Hospital - Select Role</title>
              <link rel="stylesheet" href="style.css" />
            </head>
            <body>
              <header class="site-header">
                <h1>Hospital</h1>
                <p>Select Your Role to Continue</p>
              </header>
              <main class="container">
                <section class="card">
                  <h2>Who Are You?</h2>
                  <p>Choose whether you are entering as a <strong>Patient</strong> or an <strong>Admin</strong> before accessing the system.</p>
                  %s
                  <div class="role-choices">
                    <div class="role-box">
                      <div>
                        <h3>Patient</h3>
                        <p>No login required. Access the Hospital home page, choose a doctor, describe what you are feeling, and book an appointment.</p>
                      </div>
                      <form action="/select-role" method="POST">
                        <input type="hidden" name="role" value="patient" />
                        <button type="submit" class="btn-primary" style="width: 100%%;">Continue as Patient</button>
                      </form>
                    </div>

                    <div class="role-box">
                      <div>
                        <h3>Admin</h3>
                        <p>Sign in with your admin username and password to view and manage the patient queue.</p>
                      </div>
                      <form action="/admin-login" method="POST" class="booking-form">
                        <label for="username">Username</label>
                        <input type="text" id="username" name="username" placeholder="Doc Admin" required />

                        <label for="password">Password</label>
                        <input type="password" id="password" name="password" placeholder="Enter password" required />

                        <button type="submit">Admin Login</button>
                      </form>
                    </div>
                  </div>
                </section>
              </main>
              <footer class="site-footer">
                <p>&copy; 2026 Hospital. All rights reserved.</p>
              </footer>
            </body>
            </html>
            """.formatted(errorHtml);
    }

    private static String renderAdminQueuePage() {
        StringBuilder itemsHtml = new StringBuilder();
        synchronized (patientQueue) {
            if (patientQueue.isEmpty()) {
                itemsHtml.append("<p>No patient queue requests right now.</p>");
            } else {
                for (QueueRequest req : patientQueue) {
                    itemsHtml.append("""
                        <div class="queue-card">
                          <div class="queue-header">
                            <div>
                              <strong>Queue #%d — %s</strong><br />
                              <span>Doctor: <strong>%s</strong> | Date: <strong>%s</strong></span>
                            </div>
                            <form action="/admin/remove" method="POST">
                              <input type="hidden" name="queueNumber" value="%d" />
                              <button type="submit" class="btn-remove">Remove</button>
                            </form>
                          </div>
                          <div class="symptom-box">
                            <strong>What the Patient is Feeling:</strong>
                            <p>%s</p>
                          </div>
                        </div>
                        """.formatted(
                            req.getQueueNumber(),
                            escapeHtml(req.getPatientName()),
                            escapeHtml(req.getDoctor()),
                            escapeHtml(req.getVisitDate()),
                            req.getQueueNumber(),
                            escapeHtml(req.getSymptoms())
                        ));
                }
            }
        }

        return """
            <!DOCTYPE html>
            <html lang="en">
            <head>
              <meta charset="UTF-8" />
              <meta name="viewport" content="width=device-width, initial-scale=1.0" />
              <title>Hospital - Admin Queue</title>
              <link rel="stylesheet" href="style.css" />
            </head>
            <body>
              <header class="site-header">
                <h1>Hospital</h1>
                <p>Admin Queue Management</p>
              </header>
              <nav class="nav-bar">
                <a href="/admin">Patient Queue</a>
                <a href="/role">Switch Role / Logout</a>
              </nav>
              <main class="container">
                <section class="card">
                  <h2>Patient Queue Requests (%d active)</h2>
                  %s
                </section>
              </main>
              <footer class="site-footer">
                <p>&copy; 2026 Hospital. All rights reserved.</p>
              </footer>
            </body>
            </html>
            """.formatted(patientQueue.size(), itemsHtml.toString());
    }

    public static void main(String[] args) throws IOException {
        Doctor[] availableDoctors = {
            new Doctor("M. Santos", "Internal Medicine"),
            new Doctor("A. Mendoza", "Pediatrics"),
            new Doctor("R. Villanueva", "Cardiology"),
            new Doctor("C. Bautista", "General Consultation")
        };

        for (Doctor d : availableDoctors) {
            System.out.println("Available: " + d.getRoleDescription());
        }

        HttpServer server = HttpServer.create(new InetSocketAddress(8080), 0);

        server.createContext("/role", exchange -> {
            exchange.getResponseHeaders().add("Set-Cookie", "hospital_role=; Path=/; Max-Age=0");
            String html = renderRoleGatePage(null);
            sendResponse(exchange, 200, "text/html; charset=UTF-8", html.getBytes(StandardCharsets.UTF_8));
        });

        server.createContext("/select-role", exchange -> {
            if ("POST".equalsIgnoreCase(exchange.getRequestMethod())) {
                String body;
                try (InputStream is = exchange.getRequestBody()) {
                    body = new String(is.readAllBytes(), StandardCharsets.UTF_8);
                }
                Map<String, String> form = parseFormData(body);
                String role = form.getOrDefault("role", "");
                if ("patient".equals(role)) {
                    exchange.getResponseHeaders().add("Set-Cookie", "hospital_role=patient; Path=/");
                    redirect(exchange, "/");
                    return;
                }
            }
            redirect(exchange, "/role");
        });

        server.createContext("/admin-login", exchange -> {
            if ("POST".equalsIgnoreCase(exchange.getRequestMethod())) {
                String body;
                try (InputStream is = exchange.getRequestBody()) {
                    body = new String(is.readAllBytes(), StandardCharsets.UTF_8);
                }
                Map<String, String> form = parseFormData(body);
                String username = form.getOrDefault("username", "");
                String password = form.getOrDefault("password", "");

                if (ADMIN_USERNAME.equals(username) && ADMIN_PASSWORD.equals(password)) {
                    exchange.getResponseHeaders().add("Set-Cookie", "hospital_role=admin; Path=/");
                    redirect(exchange, "/admin");
                    return;
                } else {
                    String html = renderRoleGatePage("Invalid admin username or password.");
                    sendResponse(exchange, 401, "text/html; charset=UTF-8", html.getBytes(StandardCharsets.UTF_8));
                    return;
                }
            }
            redirect(exchange, "/role");
        });

        server.createContext("/admin", exchange -> {
            String role = getCookieValue(exchange, "hospital_role");
            if (!"admin".equals(role)) {
                redirect(exchange, "/role");
                return;
            }
            String html = renderAdminQueuePage();
            sendResponse(exchange, 200, "text/html; charset=UTF-8", html.getBytes(StandardCharsets.UTF_8));
        });

        server.createContext("/admin/remove", exchange -> {
            String role = getCookieValue(exchange, "hospital_role");
            if (!"admin".equals(role)) {
                redirect(exchange, "/role");
                return;
            }
            if ("POST".equalsIgnoreCase(exchange.getRequestMethod())) {
                String body;
                try (InputStream is = exchange.getRequestBody()) {
                    body = new String(is.readAllBytes(), StandardCharsets.UTF_8);
                }
                Map<String, String> form = parseFormData(body);
                try {
                    int targetQueue = Integer.parseInt(form.getOrDefault("queueNumber", "-1"));
                    synchronized (patientQueue) {
                        Iterator<QueueRequest> it = patientQueue.iterator();
                        while (it.hasNext()) {
                            if (it.next().getQueueNumber() == targetQueue) {
                                it.remove();
                                break;
                            }
                        }
                    }
                } catch (NumberFormatException ignored) {
                }
            }
            redirect(exchange, "/admin");
        });

        server.createContext("/", exchange -> {
            String role = getCookieValue(exchange, "hospital_role");
            if ("admin".equals(role)) {
                redirect(exchange, "/admin");
                return;
            }
            if (!"patient".equals(role)) {
                redirect(exchange, "/role");
                return;
            }

            Path htmlPath = Path.of("index.html");
            if (Files.exists(htmlPath)) {
                byte[] bytes = Files.readAllBytes(htmlPath);
                sendResponse(exchange, 200, "text/html; charset=UTF-8", bytes);
            } else {
                sendResponse(exchange, 404, "text/plain; charset=UTF-8", "index.html not found".getBytes(StandardCharsets.UTF_8));
            }
        });

        server.createContext("/style.css", exchange -> {
            Path cssPath = Path.of("style.css");
            if (Files.exists(cssPath)) {
                byte[] bytes = Files.readAllBytes(cssPath);
                sendResponse(exchange, 200, "text/css; charset=UTF-8", bytes);
            } else {
                sendResponse(exchange, 404, "text/plain; charset=UTF-8", "style.css not found".getBytes(StandardCharsets.UTF_8));
            }
        });

        server.createContext("/book", exchange -> {
            String role = getCookieValue(exchange, "hospital_role");
            if (!"patient".equals(role)) {
                redirect(exchange, "/role");
                return;
            }

            if ("POST".equalsIgnoreCase(exchange.getRequestMethod())) {
                String body;
                try (InputStream is = exchange.getRequestBody()) {
                    body = new String(is.readAllBytes(), StandardCharsets.UTF_8);
                }
                Map<String, String> form = parseFormData(body);
                String patient = form.getOrDefault("patientName", "Walk-in Patient").trim();
                if (patient.isEmpty()) {
                    patient = "Walk-in Patient";
                }
                String doctor = form.getOrDefault("doctor", "Dr. C. Bautista (General Consultation)").trim();
                String visitDate = form.getOrDefault("visitDate", "Today").trim();
                String symptoms = form.getOrDefault("symptoms", "No description provided.").trim();
                if (symptoms.isEmpty()) {
                    symptoms = "No description provided.";
                }

                Hospital visit = new Hospital("Hospital", patient);
                int queueNum = Hospital.getTotalPatients();

                synchronized (patientQueue) {
                    patientQueue.add(new QueueRequest(queueNum, patient, doctor, visitDate, symptoms));
                }

                System.out.println(visit.bookAppointment(doctor, visitDate, queueNum) + " | Symptoms: " + symptoms);

                String responseHtml = """
                    <!DOCTYPE html>
                    <html lang="en">
                    <head>
                      <meta charset="UTF-8" />
                      <title>Hospital - Appointment Confirmed</title>
                      <link rel="stylesheet" href="style.css" />
                    </head>
                    <body>
                      <header class="site-header">
                        <h1>Hospital</h1>
                        <p>Appointment Confirmation</p>
                      </header>
                      <main class="container">
                        <section class="card">
                          <h2>Booking Status</h2>
                          <div class="confirmation">
                            Appointment confirmed for <strong>%s</strong> with <strong>%s</strong> on <strong>%s</strong>. Queue #%d.
                          </div>
                          <div class="symptom-box">
                            <strong>Reported Symptoms / Feeling:</strong>
                            <p>%s</p>
                          </div>
                          <p style="margin-top: 0.75rem;">Total Registered Patients Today: <strong>%d</strong></p>
                          <a href="/" class="back-link">&larr; Back to Hospital Home</a>
                        </section>
                      </main>
                    </body>
                    </html>
                    """.formatted(
                        escapeHtml(patient),
                        escapeHtml(doctor),
                        escapeHtml(visitDate),
                        queueNum,
                        escapeHtml(symptoms),
                        Hospital.getTotalPatients()
                    );

                sendResponse(exchange, 200, "text/html; charset=UTF-8", responseHtml.getBytes(StandardCharsets.UTF_8));
            } else {
                redirect(exchange, "/");
            }
        });

        server.start();
        System.out.println("Hospital server running at http://localhost:8080");
    }
}
