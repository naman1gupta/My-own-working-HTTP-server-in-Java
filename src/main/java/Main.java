import java.io.IOException;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.HashMap;
import java.util.Map;

public class Main {
  public static void main(String[] args) {
    // You can use print statements as follows for debugging, they'll be visible when running tests.
    System.out.println("Logs from your program will appear here!");

    try {
      ServerSocket serverSocket = new ServerSocket(4221);
    
      // Since the tester restarts your program quite often, setting SO_REUSEADDR
      // ensures that we don't run into 'Address already in use' errors
      serverSocket.setReuseAddress(true);
    
      // Handle multiple connections concurrently
      while (true) {
        Socket clientSocket = serverSocket.accept(); // Wait for connection from client.
        System.out.println("accepted new connection");

        new Thread(() -> {
          try {
            BufferedReader reader = new BufferedReader(
              new InputStreamReader(clientSocket.getInputStream(), StandardCharsets.US_ASCII)
            );
            String requestLine = reader.readLine();
            System.out.println("requestLine=" + requestLine);

            String path = "/";
            if (requestLine != null) {
              String[] parts = requestLine.split(" ");
              if (parts.length >= 2) {
                path = parts[1];
              }
            }
            System.out.println("parsed path=" + path);

            // Parse headers (case-insensitive)
            Map<String, String> headers = new HashMap<>();
            String headerLine;
            while ((headerLine = reader.readLine()) != null && !headerLine.isEmpty()) {
              int colonIndex = headerLine.indexOf(":");
              if (colonIndex > -1) {
                String name = headerLine.substring(0, colonIndex).trim().toLowerCase();
                String value = headerLine.substring(colonIndex + 1).trim();
                headers.put(name, value);
              }
            }

            OutputStream outputStream = clientSocket.getOutputStream();

            String response;
            if ("/".equals(path)) {
              response = "HTTP/1.1 200 OK\r\n\r\n";
            } else if (path.startsWith("/echo/")) {
              String body = path.substring("/echo/".length());
              int contentLength = body.getBytes(StandardCharsets.UTF_8).length;
              response = "HTTP/1.1 200 OK\r\n" +
                         "Content-Type: text/plain\r\n" +
                         "Content-Length: " + contentLength + "\r\n" +
                         "\r\n" +
                         body;
            } else if ("/user-agent".equals(path)) {
              String userAgent = headers.getOrDefault("user-agent", "");
              int contentLength = userAgent.getBytes(StandardCharsets.US_ASCII).length;
              response = "HTTP/1.1 200 OK\r\n" +
                         "Content-Type: text/plain\r\n" +
                         "Content-Length: " + contentLength + "\r\n" +
                         "\r\n" +
                         userAgent;
            } else {
              response = "HTTP/1.1 404 Not Found\r\n\r\n";
            }

            outputStream.write(response.getBytes(StandardCharsets.US_ASCII));
            outputStream.flush();
          } catch (IOException e) {
            System.out.println("IOException: " + e.getMessage());
          } finally {
            try { clientSocket.close(); } catch (IOException ignored) {}
          }
        }).start();
      }
      // serverSocket will remain open to accept further connections
    } catch (IOException e) {
      System.out.println("IOException: " + e.getMessage());
    }
  }
}
