package com.smarted.simpledownloader.net;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.Charset;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Servidor HTTP minimo (HTTP/1.1, uma requisicao por conexao) usado pelos testes
 * de download. Permite simular respostas 200, erros HTTP, paginas HTML,
 * redirecionamentos e conexoes interrompidas no meio do arquivo.
 */
final class TestHttpServer implements Closeable {

    static final Charset UTF8 = Charset.forName("UTF-8");

    interface Handler {
        Response handle(Request request) throws IOException;
    }

    static final class Request {
        final String method;
        final String path;
        final String query;
        final Map<String, String> headers;
        final byte[] body;

        Request(String method, String path, String query, Map<String, String> headers, byte[] body) {
            this.method = method;
            this.path = path;
            this.query = query;
            this.headers = headers;
            this.body = body;
        }

        String header(String name) {
            return headers.get(name.toLowerCase(Locale.US));
        }
    }

    static final class Response {
        int code = 200;
        String contentType = "application/octet-stream";
        byte[] body = new byte[0];
        String location;
        /** Tamanho declarado no Content-Length; -1 = sem cabecalho (ate fechar a conexao). */
        long declaredLength = -1L;
        /** Encerra a conexao depois de enviar apenas a metade do corpo. */
        boolean dropHalf;
        /** Encerra a conexao sem responder. */
        boolean dropConnection;

        static Response ok(byte[] body) {
            Response response = new Response();
            response.body = body;
            return response;
        }

        static Response html(String text) {
            Response response = ok(text.getBytes(UTF8));
            response.contentType = "text/html; charset=utf-8";
            return response;
        }

        static Response status(int code) {
            Response response = new Response();
            response.code = code;
            response.contentType = "text/plain";
            response.body = ("erro " + code).getBytes(UTF8);
            return response;
        }

        static Response redirect(String location) {
            Response response = new Response();
            response.code = 302;
            response.location = location;
            return response;
        }
    }

    private final ServerSocket socket;
    private final Map<String, Handler> handlers = new HashMap<>();
    private final List<Request> requests = new CopyOnWriteArrayList<>();
    private volatile boolean running = true;
    private Thread thread;

    TestHttpServer() throws IOException {
        socket = new ServerSocket(0, 50, InetAddress.getLoopbackAddress());
    }

    String baseUrl() {
        return "http://127.0.0.1:" + socket.getLocalPort();
    }

    String url(String path) {
        return baseUrl() + path;
    }

    /** Registra um tratador para "METODO /caminho". */
    void on(String method, String path, Handler handler) {
        handlers.put(method + " " + path, handler);
    }

    /** Requisicoes recebidas, na ordem. */
    List<Request> requests() {
        return requests;
    }

    void start() {
        thread = new Thread(new Runnable() {
            @Override
            public void run() {
                acceptLoop();
            }
        }, "test-http");
        thread.setDaemon(true);
        thread.start();
    }

    private void acceptLoop() {
        while (running) {
            Socket client = null;
            try {
                client = socket.accept();
                handle(client);
            } catch (IOException e) {
                if (running) {
                    continue;
                }
                return;
            } finally {
                if (client != null) {
                    try {
                        client.close();
                    } catch (IOException ignored) {
                        // Nada a fazer.
                    }
                }
            }
        }
    }

    private void handle(Socket client) throws IOException {
        BufferedInputStream in = new BufferedInputStream(client.getInputStream());
        String requestLine = readLine(in);
        if (requestLine == null || requestLine.isEmpty()) {
            return;
        }
        String[] parts = requestLine.split(" ");
        String method = parts[0];
        String target = parts.length > 1 ? parts[1] : "/";
        String path = target;
        String query = "";
        int question = target.indexOf('?');
        if (question >= 0) {
            path = target.substring(0, question);
            query = target.substring(question + 1);
        }

        Map<String, String> headers = new HashMap<>();
        String line;
        while ((line = readLine(in)) != null && !line.isEmpty()) {
            int colon = line.indexOf(':');
            if (colon > 0) {
                headers.put(line.substring(0, colon).trim().toLowerCase(Locale.US),
                        line.substring(colon + 1).trim());
            }
        }

        byte[] body = new byte[0];
        String length = headers.get("content-length");
        if (length != null) {
            int size = Integer.parseInt(length);
            body = new byte[size];
            int read = 0;
            while (read < size) {
                int count = in.read(body, read, size - read);
                if (count < 0) {
                    break;
                }
                read += count;
            }
        }

        Request request = new Request(method, path, query, headers, body);
        requests.add(request);

        Handler handler = handlers.get(method + " " + path);
        Response response;
        if (handler == null) {
            response = Response.status(404);
        } else {
            try {
                response = handler.handle(request);
            } catch (RuntimeException e) {
                response = Response.status(500);
            }
        }
        if (response.dropConnection) {
            return;
        }
        write(client.getOutputStream(), response);
    }

    private static void write(OutputStream out, Response response) throws IOException {
        long length = response.declaredLength >= 0L ? response.declaredLength : response.body.length;
        StringBuilder head = new StringBuilder();
        head.append("HTTP/1.1 ").append(response.code).append(' ').append(reason(response.code)).append("\r\n");
        if (response.location != null) {
            head.append("Location: ").append(response.location).append("\r\n");
        }
        // dropHalf: declara o tamanho inteiro, mas envia so a metade e fecha a conexao.
        head.append("Content-Length: ").append(length).append("\r\n");
        if (response.contentType != null) {
            head.append("Content-Type: ").append(response.contentType).append("\r\n");
        }
        head.append("Connection: close\r\n\r\n");
        out.write(head.toString().getBytes(UTF8));
        int count = response.dropHalf ? response.body.length / 2 : response.body.length;
        out.write(response.body, 0, count);
        out.flush();
    }

    private static String reason(int code) {
        switch (code) {
            case 200:
                return "OK";
            case 301:
                return "Moved Permanently";
            case 302:
                return "Found";
            case 304:
                return "Not Modified";
            case 400:
                return "Bad Request";
            case 401:
                return "Unauthorized";
            case 403:
                return "Forbidden";
            case 404:
                return "Not Found";
            case 409:
                return "Conflict";
            case 500:
                return "Internal Server Error";
            default:
                return "Status";
        }
    }

    private static String readLine(InputStream in) throws IOException {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        int value;
        while ((value = in.read()) != -1) {
            if (value == '\n') {
                break;
            }
            if (value != '\r') {
                buffer.write(value);
            }
        }
        if (value == -1 && buffer.size() == 0) {
            return null;
        }
        return new String(buffer.toByteArray(), UTF8);
    }

    @Override
    public void close() {
        running = false;
        try {
            socket.close();
        } catch (IOException ignored) {
            // Nada a fazer.
        }
        if (thread != null) {
            thread.interrupt();
        }
    }
}
