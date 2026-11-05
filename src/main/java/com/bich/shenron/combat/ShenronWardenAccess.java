package com.bich.shenron.combat;

/** Per-Warden flag synchronized by vanilla entity metadata. */
public interface ShenronWardenAccess {
    boolean shenron$isSummoned();
    void shenron$setSummoned(boolean value);
}
