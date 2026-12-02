package com.example.f1app;

public class winnersWdcList {

    public static final int DRIVER = 0;
    public static final int SEPARATOR = 1;
    public static final int HEADER = 2;

    /** How the right column of a driver row is drawn. */
    public static final int KIND_NONE = 0;
    public static final int KIND_FIXED = 1;
    public static final int KIND_TEXT = 2;
    public static final int KIND_MUTED = 3;

    private final int type;
    private final driversWDCPointsList driver;
    private final String title;
    private final boolean settled;
    private final String statusText;
    private final int statusKind;

    private winnersWdcList(
            int type,
            driversWDCPointsList driver,
            String title,
            boolean settled,
            String statusText,
            int statusKind) {

        this.type = type;
        this.driver = driver;
        this.title = title;
        this.settled = settled;
        this.statusText = statusText;
        this.statusKind = statusKind;
    }

    public static winnersWdcList driver(driversWDCPointsList driver) {
        return new winnersWdcList(DRIVER, driver, null, false, null, KIND_NONE);
    }

    public static winnersWdcList driver(driversWDCPointsList driver, boolean settled) {
        return new winnersWdcList(DRIVER, driver, null, settled, null, KIND_NONE);
    }

    public static winnersWdcList driver(
            driversWDCPointsList driver, boolean settled, String statusText, int statusKind) {
        return new winnersWdcList(DRIVER, driver, null, settled, statusText, statusKind);
    }

    public static winnersWdcList separator() {
        return new winnersWdcList(SEPARATOR, null, null, false, null, KIND_NONE);
    }

    public static winnersWdcList header(String title) {
        return new winnersWdcList(HEADER, null, title, false, null, KIND_NONE);
    }

    public int getType() {
        return type;
    }

    public driversWDCPointsList getDriver() {
        return driver;
    }

    public String getTitle() {
        return title;
    }

    public boolean isSettled() {
        return settled;
    }

    public String getStatusText() {
        return statusText;
    }

    public int getStatusKind() {
        return statusKind;
    }
}
