package com.lcronx.fvc;

import com.jcraft.jsch.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** One SSH login on the Force: commands, and the add-in's HTTP answers through the same connection (no local port). */
final class Ssh {
    static final class Result { int code; String out = "", err = ""; }
    static final class HttpError extends IOException {
        final int code;
        HttpError(int code, String text) { super("HTTP " + code + ": " + text); this.code = code; }
    }
    static final class NeedsPassphrase extends IOException { NeedsPassphrase() { super("The SSH key needs its passphrase."); } }

    static final Timer TIMER = new Timer("timeouts", true);
    static {
        // Android's own Ed25519 / X25519 is missing before Android 13: use the bundled BouncyCastle ones
        JSch.setConfig("ssh-ed25519", "com.jcraft.jsch.bc.SignatureEd25519");
        JSch.setConfig("ssh-ed448", "com.jcraft.jsch.bc.SignatureEd448");
        JSch.setConfig("keypairgen.eddsa", "com.jcraft.jsch.bc.KeyPairGenEdDSA");
        JSch.setConfig("keypairgen_fromprivate.eddsa", "com.jcraft.jsch.bc.KeyPairGenEdDSA");
        JSch.setConfig("xdh", "com.jcraft.jsch.bc.XDH");
        JSch.setConfig("kex", "curve25519-sha256,curve25519-sha256@libssh.org,ecdh-sha2-nistp256,ecdh-sha2-nistp384,"
                + "diffie-hellman-group14-sha256,diffie-hellman-group14-sha1");
        // Forces run anything from an old to a new SSH server: old RSA answers are accepted last
        JSch.setConfig("server_host_key", "ssh-ed25519,ecdsa-sha2-nistp256,rsa-sha2-512,rsa-sha2-256,ssh-rsa");
        JSch.setConfig("PubkeyAcceptedAlgorithms", "ssh-ed25519,ecdsa-sha2-nistp256,ecdsa-sha2-nistp384,"
                + "ecdsa-sha2-nistp521,rsa-sha2-512,rsa-sha2-256,ssh-rsa");
        JSch.setConfig("StrictHostKeyChecking", "no");
        JSch.setConfig("PreferredAuthentications", "publickey");
        JSch.setConfig("CheckSignatures", "");
        JSch.setConfig("CheckKexes", "");
        JSch.setConfig("CheckCiphers", "");
    }

    final String host;
    final Session s;
    final String hostKey;      // fingerprint of the machine that answered

    Ssh(String host, String keyFile, String passphrase, int timeoutMs) throws IOException {
        this.host = host;
        String h = host; int port = 22;
        int c = host.lastIndexOf(':');
        if (c > 0 && host.indexOf(':') == c) { h = host.substring(0, c); port = Integer.parseInt(host.substring(c + 1)); }
        try {
            JSch j = new JSch();
            KeyPair k = KeyPair.load(j, keyFile, null);
            boolean locked = k.isEncrypted();
            boolean open = !locked || (passphrase != null && k.decrypt(passphrase));
            k.dispose();
            if (!open) throw new NeedsPassphrase();
            if (locked) j.addIdentity(keyFile, passphrase); else j.addIdentity(keyFile);
            s = j.getSession("root", h, port);
            s.setServerAliveInterval(4000);
            s.setServerAliveCountMax(2);
            s.setDaemonThread(true);
            s.connect(timeoutMs);
            HostKey hk = s.getHostKey();
            hostKey = hk == null ? "" : hk.getType() + " " + hk.getFingerPrint(j);
        } catch (JSchException e) {
            throw new IOException(explain(e), e);
        }
    }

    static String explain(Exception e) {
        String m = String.valueOf(e.getMessage());
        if (m.contains("Auth fail") || m.contains("Auth cancel")) return "The Force answered but refused the SSH key.";
        if (m.contains("invalid privatekey")) return "That file is not an SSH private key.";
        if (m.contains("timeout") || m.contains("timed out")) return "Nothing answered at that address.";
        if (m.contains("ECONNREFUSED") || m.contains("Connection refused")) return "That address answered, but SSH is off there.";
        if (m.contains("EHOSTUNREACH") || m.contains("No route") || m.contains("ENETUNREACH") || m.contains("unreachable"))
            return "That address is not on this network.";
        return m;
    }

    boolean alive() { return s.isConnected(); }
    void close() { try { s.disconnect(); } catch (Exception ignored) { } }

    Result exec(String cmd, byte[] in, int timeoutMs) throws IOException {
        Result r = new Result();
        try {
            final ChannelExec ch = (ChannelExec) s.openChannel("exec");
            ch.setCommand(cmd);
            ByteArrayOutputStream err = new ByteArrayOutputStream(), out = new ByteArrayOutputStream();
            ch.setErrStream(err);
            ch.setInputStream(in == null ? null : new ByteArrayInputStream(in));
            InputStream is = ch.getInputStream();
            final boolean[] late = {false};
            TimerTask t = new TimerTask() { public void run() { late[0] = true; ch.disconnect(); } };
            TIMER.schedule(t, timeoutMs);
            try {
                ch.connect(10000);
                byte[] b = new byte[16384];
                for (int n; (n = is.read(b)) >= 0; ) out.write(b, 0, n);
                while (!ch.isClosed() && !late[0]) Thread.sleep(5);
            } catch (InterruptedException e) {
                throw new InterruptedIOException();
            } finally { t.cancel(); r.code = ch.getExitStatus(); ch.disconnect(); }
            if (late[0]) throw new IOException("The Force took too long to answer.");
            r.out = out.toString("UTF-8"); r.err = err.toString("UTF-8");
            return r;
        } catch (JSchException e) { throw new IOException(explain(e), e); }
    }

    /** A command that keeps running; read its output until it ends. */
    ChannelExec stream(String cmd) throws IOException {
        try {
            ChannelExec ch = (ChannelExec) s.openChannel("exec");
            ch.setCommand(cmd);
            ch.setInputStream(null);
            return ch;
        } catch (JSchException e) { throw new IOException(explain(e), e); }
    }

    Channel open(int port, final InputStream[] io, OutputStream[] oo) throws IOException {
        try {
            ChannelDirectTCPIP ch = (ChannelDirectTCPIP) s.openChannel("direct-tcpip");
            ch.setHost("127.0.0.1"); ch.setPort(port);
            ch.setOrgIPAddress("127.0.0.1"); ch.setOrgPort(1);
            io[0] = ch.getInputStream(); oo[0] = ch.getOutputStream();
            ch.connect(6000);
            return ch;
        } catch (JSchException e) { throw new IOException("The controller's add-in did not answer.", e); }
    }

    static String line(InputStream is) throws IOException {
        StringBuilder sb = new StringBuilder();
        for (int c; (c = is.read()) >= 0; ) { if (c == '\n') return sb.toString().trim(); sb.append((char) c); }
        if (sb.length() == 0) throw new EOFException("closed");
        return sb.toString().trim();
    }

    String http(int port, String path, String post, int timeoutMs) throws IOException {
        InputStream[] in = {null}; OutputStream[] out = {null};
        final Channel ch = open(port, in, out);
        TimerTask t = new TimerTask() { public void run() { ch.disconnect(); } };
        TIMER.schedule(t, timeoutMs);
        try {
            byte[] body = post == null ? null : post.getBytes(StandardCharsets.UTF_8);
            String head = (post == null ? "GET " : "POST ") + path + " HTTP/1.1\r\nHost: 127.0.0.1:" + port + "\r\nConnection: close\r\n"
                    + (body == null ? "" : "Content-Type: application/json\r\nContent-Length: " + body.length + "\r\n") + "\r\n";
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            b.write(head.getBytes(StandardCharsets.US_ASCII));
            if (body != null) b.write(body);
            out[0].write(b.toByteArray()); out[0].flush();
            BufferedInputStream is = new BufferedInputStream(in[0], 16384);
            String[] st = line(is).split(" ", 3);
            int code = st.length > 1 ? Integer.parseInt(st[1]) : 0, len = -1;
            for (String l; !(l = line(is)).isEmpty(); )
                if (l.toLowerCase(Locale.ROOT).startsWith("content-length:")) len = Integer.parseInt(l.substring(15).trim());
            ByteArrayOutputStream r = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            while (len < 0 || r.size() < len) {
                int n = is.read(buf, 0, len < 0 ? buf.length : Math.min(buf.length, len - r.size()));
                if (n < 0) break;
                r.write(buf, 0, n);
            }
            String text = r.toString("UTF-8");
            if (code != 200) throw new HttpError(code, text.trim());
            return text;
        } finally { t.cancel(); ch.disconnect(); }
    }
}
