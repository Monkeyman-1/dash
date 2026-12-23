package uk.tinker.dash;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Latest readings, each with its age, so an old number is never shown as live. Plain Java. */
final class Car {
    private final float[] val = new float[0x61];
    private final long[] at = new long[0x61];
    private List<String> stored = Collections.emptyList(), pending = Collections.emptyList();
    private String codeState = "Not read yet";
    volatile String link = "NO PLUG SET";

    static long now() { return System.nanoTime() / 1000000L; }

    synchronized void put(int pid, float v) {
        if (Float.isNaN(v)) return;
        val[pid] = v;
        at[pid] = now();
    }

    synchronized float get(int pid) {
        long limit = pid == Obd.RPM || pid == Obd.SPEED ? 2500 : 20000;
        return at[pid] == 0 || now() - at[pid] > limit ? Float.NaN : val[pid];
    }

    synchronized void forget() { java.util.Arrays.fill(at, 0); }

    synchronized void setCodes(List<String> s, List<String> p) {
        stored = s == null ? Collections.<String>emptyList() : s;
        pending = new ArrayList<String>();
        if (p != null) for (String c : p) if (!stored.contains(c)) pending.add(c);
        if (s == null) codeState = "The car gave no clear answer";
        else if (stored.isEmpty() && pending.isEmpty())
            codeState = p == null ? "No stored faults. Pending not readable" : "No faults found";
        else codeState = (stored.isEmpty() ? "" : stored.size() == 1 ? "1 fault" : stored.size() + " faults")
                + (stored.isEmpty() || pending.isEmpty() ? "" : ", ") + (pending.isEmpty() ? "" : pending.size() + " maybe");
    }

    private Check check;
    private String checkState = "";

    synchronized void setCheck(Check c, String state) {
        check = c;
        checkState = state;
    }

    synchronized Check check() { return check; }

    /** Why there is no answer yet, or "". */
    synchronized String checkState() { return checkState; }

    synchronized void setCodeState(String s) { codeState = s; }

    synchronized String codeState() { return codeState; }

    synchronized List<String> stored() { return stored; }

    synchronized List<String> pending() { return pending; }
}
