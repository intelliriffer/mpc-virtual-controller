package com.lcronx.fvc;

import java.net.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/** Finds Forces on the network this tablet is on (a router's or a phone's hotspot): who answers on SSH, takes the
 *  key and is an MPC OS machine. */
final class Finder {
    static final class Hit { String host, hostKey, kind; }
    interface Progress { void at(int done, int total); boolean stopped(); }
    static final String IS_FORCE = "if [ -x /usr/bin/MPC ] || [ -d /data/mpc-addins ] || [ -d /usr/share/Akai ]; then uname -m; tr -d '\\0' < /proc/device-tree/model 2>/dev/null; fi";

    static List<String> addresses() {
        LinkedHashSet<String> out = new LinkedHashSet<>();
        try {
            for (NetworkInterface n : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                String nm = n.getName();
                if (!n.isUp() || n.isLoopback() || nm.startsWith("rmnet") || nm.startsWith("tun") || nm.startsWith("dummy") || nm.startsWith("ccmni")) continue;
                for (InterfaceAddress ia : n.getInterfaceAddresses()) {
                    if (!(ia.getAddress() instanceof Inet4Address)) continue;
                    byte[] a = ia.getAddress().getAddress();
                    int ip = (a[0] & 255) << 24 | (a[1] & 255) << 16 | (a[2] & 255) << 8 | a[3] & 255;
                    int bits = Math.max(24, Math.min(30, ia.getNetworkPrefixLength()));
                    int mask = -1 << 32 - bits, net = ip & mask, end = net | ~mask;
                    for (int i = net + 1; i != end; i++)
                        if (i != ip) out.add((i >>> 24) + "." + (i >> 16 & 255) + "." + (i >> 8 & 255) + "." + (i & 255));
                }
            }
        } catch (SocketException ignored) { }
        return new ArrayList<>(out);
    }

    /** A quick look at every address, then, if nothing was found, a slower one (hotspots drop a burst of knocks). */
    static List<Hit> find(String keyFile, String pass, Progress p) {
        List<String> all = addresses();
        List<Hit> hits = look(all, keyFile, pass, p, 32, 1200, 0, all.size() * 2);
        if (hits.isEmpty() && !p.stopped()) hits = look(all, keyFile, pass, p, 12, 1800, all.size(), all.size() * 2);
        return hits;
    }

    private static List<Hit> look(List<String> all, final String keyFile, final String pass, final Progress p, int width, final int ms, int base, final int total) {
        final List<Hit> hits = Collections.synchronizedList(new ArrayList<Hit>());
        final AtomicInteger done = new AtomicInteger(base);
        ExecutorService ex = Executors.newFixedThreadPool(width);
        for (final String h : all) ex.execute(new Runnable() { public void run() {
            try {
                if (p.stopped()) return;
                try (Socket s = new Socket()) { s.connect(new InetSocketAddress(h, 22), ms); } catch (java.io.IOException e) { return; }
                Hit hit = check(h, keyFile, pass);
                if (hit != null) hits.add(hit);
            } finally { p.at(done.incrementAndGet(), total); }
        } });
        ex.shutdown();
        try { ex.awaitTermination(90, TimeUnit.SECONDS); } catch (InterruptedException ignored) { }
        ex.shutdownNow();
        return new ArrayList<>(hits);
    }

    static Hit check(String host, String keyFile, String pass) {
        Ssh s = null;
        try {
            s = new Ssh(host, keyFile, pass, 8000);
            String t = s.exec(IS_FORCE, null, 8000).out.trim();
            if (t.isEmpty()) return null;
            Hit h = new Hit(); h.host = host; h.hostKey = s.hostKey; h.kind = t.startsWith("aarch64") ? "Force 2" : "Force";
            return h;
        } catch (Exception e) { return null; } finally { if (s != null) s.close(); }
    }
}
