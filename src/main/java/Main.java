import java.io.IOException;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.HashMap;
import java.util.Map;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.io.ByteArrayOutputStream;
import java.util.zip.GZIPOutputStream;

public class Main {
  public static void main(String[] args) {
    // You can use print statements as follows for debugging, they'll be visible when running tests.
    System.out.println("Logs from your program will appear here!");

    try {
      // Parse --directory flag
      String baseDirectory = null;
      for (int i = 0; i < args.length - 1; i++) {
        if ("--directory".equals(args[i])) {
          baseDirectory = args[i + 1];
          break;
        }
      }
      final String filesRoot = baseDirectory;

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
            OutputStream outputStream = clientSocket.getOutputStream();

            while (true) {
              String requestLine = reader.readLine();
              System.out.println("requestLine=" + requestLine);

              if (requestLine == null) {
                break; // client closed connection
              }
              if (requestLine.isEmpty()) {
                // Ignore stray CRLFs between requests
                continue;
              }

              String method = "GET";
              String path = "/";
              String[] parts = requestLine.split(" ");
              if (parts.length >= 1) {
                method = parts[0];
              }
              if (parts.length >= 2) {
                path = parts[1];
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

              boolean shouldClose = "close".equalsIgnoreCase(headers.getOrDefault("connection", ""));

              String response;
              if ("/".equals(path)) {
                response = "HTTP/1.1 200 OK\r\n\r\n";
                outputStream.write(response.getBytes(StandardCharsets.US_ASCII));
                outputStream.flush();
              } else if (path.startsWith("/echo/")) {
                String body = path.substring("/echo/".length());
                byte[] bodyBytes = body.getBytes(StandardCharsets.UTF_8);

                boolean gzipAccepted = false;
                String acceptEncoding = headers.get("accept-encoding");
                if (acceptEncoding != null) {
                  String[] encodings = acceptEncoding.split(",");
                  for (String enc : encodings) {
                    if (enc.trim().equalsIgnoreCase("gzip")) {
                      gzipAccepted = true;
                      break;
                    }
                  }
                }

                if (gzipAccepted) {
                  byte[] compressed;
                  try {
                    compressed = gzipCompress(bodyBytes);
                  } catch (IOException e) {
                    compressed = bodyBytes;
                    gzipAccepted = false;
                  }
                  StringBuilder header = new StringBuilder();
                  header.append("HTTP/1.1 200 OK\r\n");
                  header.append("Content-Type: text/plain\r\n");
                  header.append("Content-Encoding: gzip\r\n");
                  header.append("Content-Length: ").append(compressed.length).append("\r\n");
                  header.append("\r\n");
                  outputStream.write(header.toString().getBytes(StandardCharsets.US_ASCII));
                  outputStream.write(compressed);
                  outputStream.flush();
                } else {
                  int contentLength = bodyBytes.length;
                  StringBuilder sb = new StringBuilder();
                  sb.append("HTTP/1.1 200 OK\r\n");
                  sb.append("Content-Type: text/plain\r\n");
                  sb.append("Content-Length: ").append(contentLength).append("\r\n");
                  sb.append("\r\n");
                  sb.append(body);
                  response = sb.toString();
                  outputStream.write(response.getBytes(StandardCharsets.US_ASCII));
                  outputStream.flush();
                }
              } else if ("/user-agent".equals(path)) {
                String userAgent = headers.getOrDefault("user-agent", "");
                int contentLength = userAgent.getBytes(StandardCharsets.US_ASCII).length;
                response = "HTTP/1.1 200 OK\r\n" +
                           "Content-Type: text/plain\r\n" +
                           "Content-Length: " + contentLength + "\r\n" +
                           "\r\n" +
                           userAgent;
                outputStream.write(response.getBytes(StandardCharsets.US_ASCII));
                outputStream.flush();
              } else if (path.startsWith("/files/")) {
                if (filesRoot == null) {
                  response = "HTTP/1.1 404 Not Found\r\n\r\n";
                  outputStream.write(response.getBytes(StandardCharsets.US_ASCII));
                  outputStream.flush();
                } else {
                  String filename = path.substring("/files/".length());
                  Path filePath = Paths.get(filesRoot, filename);
                  if ("POST".equalsIgnoreCase(method)) {
                    String contentLengthHeader = headers.get("content-length");
                    int contentLength = 0;
                    if (contentLengthHeader != null && !contentLengthHeader.isEmpty()) {
                      try {
                        contentLength = Integer.parseInt(contentLengthHeader);
                      } catch (NumberFormatException ignored) {}
                    }
                    char[] bodyChars = new char[contentLength];
                    int totalRead = 0;
                    while (totalRead < contentLength) {
                      int read = reader.read(bodyChars, totalRead, contentLength - totalRead);
                      if (read == -1) {
                        break;
                      }
                      totalRead += read;
                    }
                    String bodyStr = new String(bodyChars, 0, totalRead);
                    byte[] fileWriteBytes = bodyStr.getBytes(StandardCharsets.US_ASCII);
                    try {
                      Files.write(filePath, fileWriteBytes);
                      String header = "HTTP/1.1 201 Created\r\n\r\n";
                      outputStream.write(header.getBytes(StandardCharsets.US_ASCII));
                      outputStream.flush();
                    } catch (IOException e) {
                      String err = "HTTP/1.1 500 Internal Server Error\r\n\r\n";
                      outputStream.write(err.getBytes(StandardCharsets.US_ASCII));
                      outputStream.flush();
                    }
                  } else {
                    if (Files.exists(filePath) && Files.isRegularFile(filePath)) {
                      try {
                        byte[] fileBytes = Files.readAllBytes(filePath);
                        String header = "HTTP/1.1 200 OK\r\n" +
                                        "Content-Type: application/octet-stream\r\n" +
                                        "Content-Length: " + fileBytes.length + "\r\n" +
                                        "\r\n";
                        outputStream.write(header.getBytes(StandardCharsets.US_ASCII));
                        outputStream.write(fileBytes);
                        outputStream.flush();
                      } catch (IOException e) {
                        String err = "HTTP/1.1 404 Not Found\r\n\r\n";
                        outputStream.write(err.getBytes(StandardCharsets.US_ASCII));
                        outputStream.flush();
                      }
                    } else {
                      response = "HTTP/1.1 404 Not Found\r\n\r\n";
                      outputStream.write(response.getBytes(StandardCharsets.US_ASCII));
                      outputStream.flush();
                    }
                  }
                }
              } else {
                response = "HTTP/1.1 404 Not Found\r\n\r\n";
                outputStream.write(response.getBytes(StandardCharsets.US_ASCII));
                outputStream.flush();
              }

              if (shouldClose) {
                break;
              }
            }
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

  private static byte[] gzipCompress(byte[] input) throws IOException {
    ByteArrayOutputStream byteArrayOutputStream = new ByteArrayOutputStream();
    GZIPOutputStream gzipOutputStream = new GZIPOutputStream(byteArrayOutputStream);
    gzipOutputStream.write(input);
    gzipOutputStream.close();
    return byteArrayOutputStream.toByteArray();
  }
}
