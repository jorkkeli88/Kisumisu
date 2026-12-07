package fi.liekki;

import java.io.Closeable;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.zip.CRC32;

import javax.crypto.Cipher;
import javax.crypto.spec.SecretKeySpec;

/** Minimal Tuya LAN protocol 3.3 client for colour bulbs. */
public class TuyaBulb implements Closeable {
    private static final int PORT = 6668;
    private static final int CMD_CONTROL = 7;
    private static final int CMD_QUERY = 10;

    private final String ip;
    private final String id;
    private final byte[] key;
    private Socket socket;
    private OutputStream out;
    private int seq = 1;
    private boolean typeB = true;

    public TuyaBulb(String ip, String id, String localKey) {
        this.ip = ip;
        this.id = id.replaceAll("[^A-Za-z0-9]", "");
        this.key = localKey.getBytes(StandardCharsets.UTF_8);
        if (key.length != 16) {
            throw new IllegalArgumentException("Local key pitää olla 16 merkkiä");
        }
    }

    public void connect() throws Exception {
        close();
        socket = new Socket();
        socket.connect(new InetSocketAddress(ip, PORT), 4000);
        socket.setTcpNoDelay(true);
        socket.setSoTimeout(4000);
        out = socket.getOutputStream();
        detectType();
        socket.setSoTimeout(0);
        final InputStream in = socket.getInputStream();
        // Vastaukset luetaan pois, ettei puskuri täyty
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                byte[] buf = new byte[1024];
                try {
                    while (in.read(buf) >= 0) { /* discard */ }
                } catch (IOException ignored) { }
            }
        });
        t.setDaemon(true);
        t.start();
    }

    private void detectType() {
        try {
            String q = "{\"gwId\":\"" + id + "\",\"devId\":\"" + id + "\"}";
            send(CMD_QUERY, encrypt(q.getBytes(StandardCharsets.UTF_8)));
            DataInputStream in = new DataInputStream(socket.getInputStream());
            for (int i = 0; i < 5; i++) {
                byte[] header = new byte[16];
                in.readFully(header);
                int len = ByteBuffer.wrap(header, 12, 4).getInt();
                if (len < 12 || len > 4096) {
                    return;
                }
                byte[] body = new byte[len];
                in.readFully(body);
                int off = 4; // retcode
                int end = len - 8; // crc + suffix
                if (end - off >= 15 && body[off] == '3' && body[off + 1] == '.') {
                    off += 15;
                }
                if (end <= off) {
                    continue;
                }
                byte[] data = new byte[end - off];
                System.arraycopy(body, off, data, 0, data.length);
                String json;
                try {
                    json = new String(decrypt(data), StandardCharsets.UTF_8);
                } catch (Exception e) {
                    json = new String(data, StandardCharsets.UTF_8);
                }
                if (json.contains("\"dps\"")) {
                    typeB = !(json.contains("\"1\"") && json.contains("\"5\"") && !json.contains("\"20\""));
                    return;
                }
            }
        } catch (Exception ignored) {
            // Oletetaan tyyppi B (DP 20-24)
        }
    }

    public void setHsv(float h, float s, float v) throws Exception {
        int hh = Math.round(h) % 361;
        String value;
        if (typeB) {
            value = String.format(Locale.US, "%04x%04x%04x", hh, Math.round(s * 1000), Math.round(v * 1000));
            control("{\"20\":true,\"21\":\"colour\",\"24\":\"" + value + "\"}");
        } else {
            int[] rgb = hsvToRgb(h, s, v);
            value = String.format(Locale.US, "%02x%02x%02x%04x%02x%02x", rgb[0], rgb[1], rgb[2],
                    hh, Math.round(s * 255), Math.round(v * 255));
            control("{\"1\":true,\"2\":\"colour\",\"5\":\"" + value + "\"}");
        }
    }

    public void setWhite() throws Exception {
        if (typeB) {
            control("{\"20\":true,\"21\":\"white\",\"22\":1000,\"23\":600}");
        } else {
            control("{\"1\":true,\"2\":\"white\",\"3\":255,\"4\":127}");
        }
    }

    private static int[] hsvToRgb(float h, float s, float v) {
        float c = v * s;
        float x = c * (1 - Math.abs((h / 60f) % 2 - 1));
        float m = v - c;
        float r, g, b;
        if (h < 60) { r = c; g = x; b = 0; }
        else if (h < 120) { r = x; g = c; b = 0; }
        else if (h < 180) { r = 0; g = c; b = x; }
        else if (h < 240) { r = 0; g = x; b = c; }
        else if (h < 300) { r = x; g = 0; b = c; }
        else { r = c; g = 0; b = x; }
        return new int[]{Math.round((r + m) * 255), Math.round((g + m) * 255), Math.round((b + m) * 255)};
    }

    private void control(String dps) throws Exception {
        String json = "{\"devId\":\"" + id + "\",\"uid\":\"" + id + "\",\"t\":\""
                + (System.currentTimeMillis() / 1000) + "\",\"dps\":" + dps + "}";
        byte[] enc = encrypt(json.getBytes(StandardCharsets.UTF_8));
        byte[] payload = new byte[15 + enc.length];
        payload[0] = '3';
        payload[1] = '.';
        payload[2] = '3';
        System.arraycopy(enc, 0, payload, 15, enc.length);
        send(CMD_CONTROL, payload);
    }

    private synchronized void send(int cmd, byte[] payload) throws IOException {
        ByteBuffer b = ByteBuffer.allocate(16 + payload.length + 8);
        b.putInt(0x000055AA);
        b.putInt(seq++);
        b.putInt(cmd);
        b.putInt(payload.length + 8);
        b.put(payload);
        CRC32 crc = new CRC32();
        crc.update(b.array(), 0, 16 + payload.length);
        b.putInt((int) crc.getValue());
        b.putInt(0x0000AA55);
        out.write(b.array());
        out.flush();
    }

    private byte[] encrypt(byte[] data) throws Exception {
        Cipher c = Cipher.getInstance("AES/ECB/PKCS5Padding");
        c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"));
        return c.doFinal(data);
    }

    private byte[] decrypt(byte[] data) throws Exception {
        Cipher c = Cipher.getInstance("AES/ECB/PKCS5Padding");
        c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"));
        return c.doFinal(data);
    }

    @Override
    public void close() {
        if (socket != null) {
            try {
                socket.close();
            } catch (IOException ignored) { }
            socket = null;
        }
    }
}
