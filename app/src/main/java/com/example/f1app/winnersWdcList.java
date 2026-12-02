package com.example.f1app;

public class winnersWdcList {

    public static final int DRIVER = 0;
    public static final int SEPARATOR = 1;
    public static final int HEADER = 2;

    private final int type;
    private final driversWDCPointsList driver;
    private final String title;
    private final boolean settled;

    private winnersWdcList(
            int type,
            driversWDCPointsList driver,
            String title,
            boolean settled) {

        this.type = type;
        this.driver = driver;
        this.title = title;
        this.settled = settled;
    }

    public static winnersWdcList driver(driversWDCPointsList driver) {
        return new winnersWdcList(DRIVER, driver, null, false);
    }

    public static winnersWdcList driver(driversWDCPointsList driver, boolean settled) {
        return new winnersWdcList(DRIVER, driver, null, settled);
    }

    public static winnersWdcList separator() {
        return new winnersWdcList(SEPARATOR, null, null, false);
    }

    public static winnersWdcList header(String title) {
        return new winnersWdcList(HEADER, null, title, false);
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
}
