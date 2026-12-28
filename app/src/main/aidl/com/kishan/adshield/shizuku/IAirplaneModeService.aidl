package com.kishan.adshield.shizuku;

interface IAirplaneModeService {
    void destroy() = 16777114;
    boolean setAirplaneMode(boolean enable) = 1;
    boolean setMobileData(boolean enable) = 2;
    boolean setWifiEnabled(boolean enable) = 3;
    boolean setPackageEnabled(String packageName, boolean enable) = 4;
    boolean grantWriteSecureSettings(String packageName) = 5;
    boolean setPrivateDnsMode(String mode) = 6;
    boolean exemptBatteryOptimization(String packageName) = 7;
    boolean setBackgroundRestricted(String packageName, boolean restricted) = 8;
    boolean isPackageDisabled(String packageName) = 9;
    boolean isBackgroundRestricted(String packageName) = 10;
}
