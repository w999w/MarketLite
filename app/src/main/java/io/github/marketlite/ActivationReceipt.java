package io.github.marketlite;

/** A stale store process can still query the provider after the module has been upgraded. */
enum ActivationReceipt {
    NONE, WRONG_ENTRY, WAITING, VERIFIED;
    static ActivationReceipt assess(boolean installed,long seen,long changed,long since,String entry) {
        if(!installed || seen<=0 || seen<changed)return NONE;
        if(!"api102".equals(entry))return WRONG_ENTRY;
        return seen<since?WAITING:VERIFIED;
    }
}
