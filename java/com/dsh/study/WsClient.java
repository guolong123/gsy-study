package com.dsh.study;

import android.os.Handler;
import android.os.Looper;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.net.URI;
import java.security.SecureRandom;
import java.util.HashMap;
import java.util.Map;

import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

/**
 * 极简 WebSocket 客户端（RFC 6455），只为实时语音对话服务。
 * 不引第三方库：握手 + 帧编解码都手写，够用即可。
 */
public class WsClient {

    public interface Listener {
        void onOpen();

        void onMessage(String text);

        void onClosed(String reason);

        void onError(Exception e);
    }

    private Socket socket;
    private InputStream in;
    private OutputStream out;
    private Thread reader;
    private volatile boolean open = false;
    private final Handler h = new Handler(Looper.getMainLooper());
    private Listener listener;

    public static String b64(byte[] b) {
        return android.util.Base64.encodeToString(b, android.util.Base64.NO_WRAP);
    }

    public static byte[] unb64(String s) {
        return android.util.Base64.decode(s, android.util.Base64.NO_WRAP);
    }

    public boolean isOpen() {
        return open;
    }

    /** 连接，headers 里放 Authorization 等 */
    public void connect(final String url, final Map<String, String> headers, Listener l) {
        this.listener = l;
        Dbg.log("WS", "connect() 调用，当前线程 "
                + Thread.currentThread().getName());
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    Dbg.log("WS", "子线程开始连接 " + url);
                    URI u = new URI(url);
                    boolean tls = "wss".equalsIgnoreCase(u.getScheme());
                    String host = u.getHost();
                    int port = u.getPort() > 0 ? u.getPort() : (tls ? 443 : 80);
                    String path = u.getRawPath() == null ? "/" : u.getRawPath();
                    if (u.getRawQuery() != null) path += "?" + u.getRawQuery();

                    Dbg.log("WS", "准备建 socket " + host + ":" + port + " tls=" + tls);
                    socket = tls ? SSLSocketFactory.getDefault().createSocket(host, port)
                            : new Socket(host, port);
                    Dbg.log("WS", "socket 已建，开始 TLS 握手");
                    if (tls) ((SSLSocket) socket).startHandshake();
                    Dbg.log("WS", "TLS 完成，发送 HTTP Upgrade");
                    socket.setSoTimeout(0);

                    out = socket.getOutputStream();
                    in = socket.getInputStream();

                    byte[] nonce = new byte[16];
                    new SecureRandom().nextBytes(nonce);
                    String key = b64(nonce);

                    StringBuilder req = new StringBuilder();
                    req.append("GET ").append(path).append(" HTTP/1.1\r\n");
                    req.append("Host: ").append(host).append("\r\n");
                    req.append("Upgrade: websocket\r\n");
                    req.append("Connection: Upgrade\r\n");
                    req.append("Sec-WebSocket-Key: ").append(key).append("\r\n");
                    req.append("Sec-WebSocket-Version: 13\r\n");
                    req.append("User-Agent: DSH-Study/1.0\r\n");
                    if (headers != null) {
                        for (Map.Entry<String, String> e : headers.entrySet()) {
                            req.append(e.getKey()).append(": ").append(e.getValue()).append("\r\n");
                        }
                    }
                    req.append("\r\n");
                    out.write(req.toString().getBytes("UTF-8"));
                    out.flush();

                    String status = readLine(in);
                    Dbg.log("WS", "响应行 " + status);
                    // 把响应头读完整，非 101 时还要读 body —— 服务端的错误说明全在那里面
                    java.util.Map<String, String> resp = new java.util.HashMap<>();
                    String line;
                    while ((line = readLine(in)) != null && !line.isEmpty()) {
                        int c = line.indexOf(':');
                        if (c > 0) {
                            resp.put(line.substring(0, c).trim().toLowerCase(),
                                    line.substring(c + 1).trim());
                        }
                    }
                    if (status == null || !status.contains("101")) {
                        String body = "";
                        try {
                            int len = Integer.parseInt(resp.get("content-length") == null
                                    ? "0" : resp.get("content-length"));
                            if (len > 0 && len < 8192) {
                                byte[] b = new byte[len];
                                readFully(in, b);
                                body = new String(b, "UTF-8");
                            }
                        } catch (Exception ignored) {
                        }
                        Dbg.log("WS", "握手失败 body=" + body);
                        throw new IOException("握手失败：" + status
                                + (body.isEmpty() ? "" : "\n" + body)
                                + "\n地址：" + host + path);
                    }

                    open = true;
                    post(new Runnable() {
                        @Override
                        public void run() {
                            if (listener != null) listener.onOpen();
                        }
                    });
                    startReader();
                } catch (final Exception e) {
                    Dbg.err("WS", e);
                    open = false;
                    post(new Runnable() {
                        @Override
                        public void run() {
                            if (listener != null) listener.onError(e);
                        }
                    });
                }
            }
        }).start();
    }

    private void startReader() {
        reader = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    while (open) {
                        Frame f = readFrame(in);
                        if (f == null) break;
                        if (f.opcode == 0x1 || f.opcode == 0x0) {
                            final String text = new String(f.payload, "UTF-8");
                            post(new Runnable() {
                                @Override
                                public void run() {
                                    if (listener != null) listener.onMessage(text);
                                }
                            });
                        } else if (f.opcode == 0x8) {
                            break;
                        } else if (f.opcode == 0x9) {
                            sendFrame(0xA, f.payload);   // ping → pong
                        }
                    }
                } catch (final Exception ignored) {
                } finally {
                    open = false;
                    post(new Runnable() {
                        @Override
                        public void run() {
                            if (listener != null) listener.onClosed("closed");
                        }
                    });
                }
            }
        });
        reader.start();
    }

    public void send(String text) {
        try {
            sendFrame(0x1, text.getBytes("UTF-8"));
        } catch (Exception e) {
            if (listener != null) listener.onError(e);
        }
    }

    private synchronized void sendFrame(int opcode, byte[] payload) throws IOException {
        if (out == null) return;
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        b.write(0x80 | opcode);
        int len = payload.length;
        if (len < 126) {
            b.write(0x80 | len);
        } else if (len <= 0xFFFF) {
            b.write(0x80 | 126);
            b.write((len >> 8) & 0xFF);
            b.write(len & 0xFF);
        } else {
            b.write(0x80 | 127);
            for (int i = 7; i >= 0; i--) b.write((int) ((((long) len) >> (8 * i)) & 0xFF));
        }
        byte[] mask = new byte[4];
        new SecureRandom().nextBytes(mask);
        b.write(mask);
        for (int i = 0; i < payload.length; i++) {
            b.write(payload[i] ^ mask[i % 4]);
        }
        out.write(b.toByteArray());
        out.flush();
    }

    private static class Frame {
        int opcode;
        byte[] payload;
    }

    private Frame readFrame(InputStream in) throws IOException {
        int b0 = in.read();
        if (b0 < 0) return null;
        int b1 = in.read();
        if (b1 < 0) return null;
        Frame f = new Frame();
        f.opcode = b0 & 0x0F;
        boolean masked = (b1 & 0x80) != 0;
        long len = b1 & 0x7F;
        if (len == 126) {
            len = ((long) in.read() << 8) | in.read();
        } else if (len == 127) {
            len = 0;
            for (int i = 0; i < 8; i++) len = (len << 8) | in.read();
        }
        byte[] mask = new byte[4];
        if (masked) readFully(in, mask);
        f.payload = new byte[(int) len];
        readFully(in, f.payload);
        if (masked) {
            for (int i = 0; i < f.payload.length; i++) f.payload[i] ^= mask[i % 4];
        }
        return f;
    }

    private void readFully(InputStream in, byte[] buf) throws IOException {
        int off = 0;
        while (off < buf.length) {
            int n = in.read(buf, off, buf.length - off);
            if (n < 0) throw new IOException("连接断开");
            off += n;
        }
    }

    private String readLine(InputStream in) throws IOException {
        StringBuilder sb = new StringBuilder();
        int c;
        while ((c = in.read()) >= 0) {
            if (c == '\n') break;
            if (c != '\r') sb.append((char) c);
        }
        return sb.length() == 0 ? null : sb.toString();
    }

    /** 异常转成人能看懂的描述：类型 + message + 第一个堆栈帧 */
    public static String describe(Throwable e) {
        if (e == null) return "未知错误";
        StringBuilder sb = new StringBuilder();
        sb.append(e.getClass().getSimpleName());
        if (e.getMessage() != null && !e.getMessage().isEmpty()) {
            sb.append("：").append(e.getMessage());
        }
        StackTraceElement[] st = e.getStackTrace();
        if (st != null && st.length > 0) {
            sb.append("\n  @ ").append(st[0].getClassName()
                    .replace("com.dsh.study.", "")).append(".").append(st[0].getMethodName())
                    .append(":").append(st[0].getLineNumber());
        }
        if (e.getCause() != null && e.getCause() != e) {
            sb.append("\n  原因：").append(e.getCause().getClass().getSimpleName());
            if (e.getCause().getMessage() != null) {
                sb.append("：").append(e.getCause().getMessage());
            }
        }
        return sb.toString();
    }

    private void post(Runnable r) {
        h.post(r);
    }

    public void close() {
        open = false;
        try {
            if (out != null) sendFrame(0x8, new byte[0]);
        } catch (Exception ignored) {
        }
        try {
            if (socket != null) socket.close();
        } catch (Exception ignored) {
        }
        socket = null;
        in = null;
        out = null;
    }

    public static Map<String, String> headers(String k, String v) {
        Map<String, String> m = new HashMap<>();
        m.put(k, v);
        return m;
    }
}
