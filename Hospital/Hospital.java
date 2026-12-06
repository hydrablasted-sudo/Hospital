import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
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

public class Hospital {
    private String hospitalName;
    private String patientName;
    private static int totalPatients = 0;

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

    private static void sendResponse(HttpExchange exchange, int statusCode, String contentType, byte[] bytes) throws IOException {
        exchange.getResponseHeaders().set("Content-Type", contentType);
        exchange.sendResponseHeaders(statusCode, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }

    public static void main(String[] args) throws IOException {
        Doctor[] availableDoctors = {
            new Doctor("G. Mape", "Internal Medicine"),
            new Doctor("N. Dubpilas", "Pediatrics"),
            new Doctor("S. Bensay", "Cardiology"),
            new Doctor("A. Yebra", "General Consultation")
        };

        for (Doctor d : availableDoctors) {
            System.out.println("Available: " + d.getRoleDescription());
        }

        HttpServer server = HttpServer.create(new InetSocketAddress(8080), 0);

        server.createContext("/", exchange -> {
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
            if ("POST".equalsIgnoreCase(exchange.getRequestMethod())) {
                String body;
                try (InputStream is = exchange.getRequestBody()) {
                    body = new String(is.readAllBytes(), StandardCharsets.UTF_8);
                }
                Map<String, String> form = parseFormData(body);
                String patient = escapeHtml(form.getOrDefault("patientName", "Walk-in Patient"));
                String doctor = escapeHtml(form.getOrDefault("doctor", "Dr. C. Bautista (General Consultation)"));
                String visitDate = escapeHtml(form.getOrDefault("visitDate", "Today"));
                String symptoms = escapeHtml(form.getOrDefault("symptoms", "No description provided."));

                Hospital visit = new Hospital("Hospital", patient);
                int queueNum = Hospital.getTotalPatients();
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
                          <p style="margin-top: 0.75rem;">Total Registered Patients: <strong>%d</strong></p>
                          <a href="/" class="back-link">&larr; Back to Hospital Home</a>
                        </section>
                      </main>
                    </body>
                    </html>
                    """.formatted(patient, doctor, visitDate, queueNum, symptoms, Hospital.getTotalPatients());

                sendResponse(exchange, 200, "text/html; charset=UTF-8", responseHtml.getBytes(StandardCharsets.UTF_8));
            } else {
                exchange.getResponseHeaders().set("Location", "/");
                exchange.sendResponseHeaders(302, -1);
            }
        });

        server.start();
        System.out.println("Hospital server running at http://localhost:8080");
    }
}
