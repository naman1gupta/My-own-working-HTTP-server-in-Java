import java.io.IOException;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.io.BufferedReader;
import java.io.InputStreamReader;

public class Main {
  public static void main(String[] args) {
    // You can use print statements as follows for debugging, they'll be visible when running tests.
    System.out.println("Logs from your program will appear here!");

    try {
      ServerSocket serverSocket = new ServerSocket(4221);
    
      // Since the tester restarts your program quite often, setting SO_REUSEADDR
      // ensures that we don't run into 'Address already in use' errors
      serverSocket.setReuseAddress(true);
    
      // Handle multiple connections sequentially
      while (true) {
        Socket clientSocket = serverSocket.accept(); // Wait for connection from client.
        System.out.println("accepted new connection");

        BufferedReader reader = new BufferedReader(
          new InputStreamReader(clientSocket.getInputStream(), StandardCharsets.US_ASCII)
        );
        String requestLine = reader.readLine();

        String path = "/";
        if (requestLine != null) {
          String[] parts = requestLine.split(" ");
          if (parts.length >= 2) {
            path = parts[1];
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
        } else {
          response = "HTTP/1.1 404 Not Found\r\n\r\n";
        }

        outputStream.write(response.getBytes(StandardCharsets.US_ASCII));
        outputStream.flush();

        clientSocket.close();
      }
      // serverSocket will remain open to accept further connections
    } catch (IOException e) {
      System.out.println("IOException: " + e.getMessage());
    }
  }
}
