package com.lcronx.fvc;

import android.content.Context;
import android.content.SharedPreferences;
import java.io.File;
import java.util.*;
import org.json.*;

/** The saved Forces and the SSH key, kept in the app's own private storage (never backed up or sent anywhere). */
final class Store {
    static final class Force { String name = "Force", host = "", hostKey = "", screenPw = ""; }
    final List<Force> list = new ArrayList<>();
    int last = -1;
    String passphrase = "";
    private final SharedPreferences sp;
    final File key;

    Store(Context c) {
        sp = c.getSharedPreferences("fvc", Context.MODE_PRIVATE);
        key = new File(c.getFilesDir(), "ssh_key");
        try {
            JSONArray a = new JSONArray(sp.getString("forces", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i); Force f = new Force();
                f.name = o.optString("name"); f.host = o.optString("host"); f.hostKey = o.optString("hostKey"); f.screenPw = o.optString("screenPw");
                list.add(f);
            }
        } catch (JSONException ignored) { }
        last = sp.getInt("last", -1); passphrase = sp.getString("passphrase", "");
    }
    synchronized void save() {
        JSONArray a = new JSONArray();
        try {
            for (Force f : list) a.put(new JSONObject().put("name", f.name).put("host", f.host).put("hostKey", f.hostKey).put("screenPw", f.screenPw));
        } catch (JSONException ignored) { }
        sp.edit().putString("forces", a.toString()).putInt("last", last).putString("passphrase", passphrase).apply();
    }
    boolean hasKey() { return key.length() > 0; }
}
