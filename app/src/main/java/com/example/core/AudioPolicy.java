package com.example.core;

public final class AudioPolicy {
    public static final long MAX_BYTES=250L*1024*1024;
    public static final long MIN_FREE=32L*1024*1024;
    public static final int SEGMENT_MS=5*60*1000;
    public static boolean canPrepare(boolean optedIn,boolean permission,boolean visible,boolean alreadyPrepared) {
        return optedIn && permission && (visible || alreadyPrepared);
    }
    public static boolean canStart(boolean optedIn,boolean permission,boolean prepared,boolean demo,boolean localTrigger) {
        return optedIn && permission && prepared && !demo && localTrigger;
    }
    public static boolean hasSpace(long used,long free) {return used<MAX_BYTES && free>MIN_FREE;}
}
