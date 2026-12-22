package com.example.core;

import java.util.Locale;
import java.util.ArrayDeque;

public final class Rules {
    public static final long TTL = 6 * 60 * 60 * 1000L;
    public static final int MAX_HOPS = 8;
    public static final int MAX_EVENTS = 64;
    public static String mac(String value) {
        String v = value.trim().toUpperCase(Locale.ROOT).replace('-', ':');
        if (!v.matches("([0-9A-F]{2}:){5}[0-9A-F]{2}") || v.equals("00:00:00:00:00:00") || v.equals("02:00:00:00:00:00"))
            throw new IllegalArgumentException("Unesite stvarnu Bluetooth MAC adresu.");
        return v;
    }
    public static boolean sameDevice(String saved, String found) {
        try { return mac(saved).equals(mac(found)); } catch (IllegalArgumentException e) { return false; }
    }
    public static String phone(String value) {
        String v = value.replaceAll("[\\s()\\-]", "");
        if (!v.matches("\\+?[0-9]{3,15}")) throw new IllegalArgumentException("Neispravan broj.");
        return v;
    }
    public static String contactInput(String value) {
        if (!value.matches("[0-9]{9}|[0-9]{3}"))
            throw new IllegalArgumentException("Unesite tačno 9 cifara ili 3 cifre za hitni broj.");
        return value;
    }
    public static String localDisplay(String value) {
        String v = value.replaceAll("[\\s()\\-]", "");
        if (v.matches("\\+387[0-9]{8}")) return "0" + v.substring(4);
        if (v.matches("00387[0-9]{8}")) return "0" + v.substring(5);
        return v;
    }
    public static String smsDestination(String value) {
        if (value.matches("0[0-9]{8}")) return "+387" + value.substring(1);
        return value;
    }
    public static boolean ordinaryNumber(String v) {
        return v.matches("\\+?[0-9]{7,15}");
    }
    public static boolean validEnvelope(long created, long expires, int hops, long now) {
        return created > 0 && created <= now + 120000 && expires > now && expires > created
            && expires - created <= TTL && hops >= 0 && hops <= MAX_HOPS;
    }
    public static int activationRemainingSeconds(long last,long now) {
        if(last<=0)return 0;
        long elapsed=Math.max(0,now-last);
        return (int)((Math.max(0,120_000-elapsed)+999)/1000);
    }
    public static long retryDelay(int attempts) {
        return Math.min(2 * 60_000L, 30_000L * (1L << Math.min(5, Math.max(0, attempts))));
    }
    public static final class Shake {
        private final ArrayDeque<Long> peaks = new ArrayDeque<>();
        private long lastPeak = -1000, lastTrigger = -30000;
        private boolean armed = true;
        public void reset() {peaks.clear(); lastPeak=-1000; lastTrigger=-30000; armed=true;}
        public boolean sample(double g, long time) {
            if (!Double.isFinite(g) || g < 0 || time < 0) return false;
            if (g < 1.4) armed = true;
            if (g < 2.2 || !armed || time - lastPeak < 180 || time - lastTrigger < 5000) return false;
            armed = false; lastPeak = time;
            while (!peaks.isEmpty() && time - peaks.peekFirst() > 2200) peaks.removeFirst();
            peaks.add(time);
            if (peaks.size() < 2) return false;
            peaks.clear(); lastTrigger = time; return true;
        }
    }
    public static boolean canSubmitSms(String state,long next,long now) {
        return (state.isEmpty() || state.equals("permission_required") || state.equals("retryable")) && next<=now;
    }
    public static boolean safeRadioFailure(int code) { return code==2 || code==4; }
    public static String afterSentParts(int total,int sent,int[] failedCodes) {
        if(total<=0 || sent<0 || sent>total)throw new IllegalArgumentException("Invalid segment count");
        if(sent==total)return "sent";
        if(sent+failedCodes.length<total)return "submitted";
        if(sent>0)return "partial";
        for(int code:failedCodes)if(!safeRadioFailure(code))return "failed_final";
        return "retryable";
    }
    public static final class Presence {
        private final java.util.Set<String> latched = new java.util.HashSet<>();
        public void restore(String mac,boolean consumed) {if(consumed)latched.add(mac);else latched.remove(mac);}
        public void suppress(String mac,long now) {latched.add(mac);}
        public void disconnected(String mac) {latched.remove(mac);}
        public boolean appeared(String mac,long now) {return latched.add(mac);}
    }
}
