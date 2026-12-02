package com.example.f1app;

import android.util.Log;

import com.google.firebase.database.DataSnapshot;

public class predictionListItem {

    private String predictionId;
    private String category;
    private String predictionType;
    private String optionType;

    private String season;
    private Integer raceRound;

    private LocalizedText title;
    private LocalizedText description;

    private Double points;
    private Long deadline;
    private String status;

    private String constructorId;

    private String sideAId;
    private String sideATitle;
    private String sideBId;
    private String sideBTitle;

    public predictionListItem() {
    }

    /**
     * Builds an item from a record without ever throwing: a field with an unexpected type
     * becomes null, and a record that cannot be read at all is skipped (null).
     */
    static predictionListItem fromSnapshot(DataSnapshot snapshot) {
        if (snapshot == null || !snapshot.exists() || snapshot.getKey() == null) {
            return null;
        }

        try {
            predictionListItem item = new predictionListItem();

            item.setPredictionId(snapshot.getKey());
            item.setCategory(safeValue.stringAt(snapshot.child("category")));
            item.setPredictionType(safeValue.stringAt(snapshot.child("predictionType")));
            item.setOptionType(safeValue.stringAt(snapshot.child("optionType")));
            item.setSeason(safeValue.stringAt(snapshot.child("season")));
            item.setRaceRound(safeValue.integerAt(snapshot.child("raceRound")));
            item.setTitle(safeValue.localizedAt(snapshot.child("title")));
            item.setDescription(safeValue.localizedAt(snapshot.child("description")));
            item.setPoints(safeValue.doubleAt(snapshot.child("points")));
            item.setDeadline(safeValue.longAt(snapshot.child("deadline")));
            item.setStatus(safeValue.stringAt(snapshot.child("status")));
            item.setConstructorId(safeValue.stringAt(snapshot.child("constructorId")));
            item.setSideAId(safeValue.stringAt(snapshot.child("sideAId")));
            item.setSideATitle(safeValue.stringAt(snapshot.child("sideATitle")));
            item.setSideBId(safeValue.stringAt(snapshot.child("sideBId")));
            item.setSideBTitle(safeValue.stringAt(snapshot.child("sideBTitle")));

            return item;
        } catch (RuntimeException error) {
            Log.w("Predictions", "Skipped a malformed prediction " + snapshot.getKey(), error);
            return null;
        }
    }

    public String getPredictionId() {
        return predictionId;
    }

    public void setPredictionId(String value) {
        predictionId = value;
    }

    public String getCategory() {
        return category;
    }

    public void setCategory(String value) {
        category = value;
    }

    public String getPredictionType() {
        return predictionType;
    }

    public void setPredictionType(String value) {
        predictionType = value;
    }

    public String getOptionType() {
        return optionType;
    }

    public void setOptionType(String value) {
        optionType = value;
    }

    public String getSeason() {
        return season;
    }

    public void setSeason(String value) {
        season = value;
    }

    public Integer getRaceRound() {
        return raceRound;
    }

    public void setRaceRound(Integer value) {
        raceRound = value;
    }

    public LocalizedText getTitle() {
        return title;
    }

    public void setTitle(LocalizedText value) {
        title = value;
    }

    public LocalizedText getDescription() {
        return description;
    }

    public void setDescription(LocalizedText value) {
        description = value;
    }

    public Double getPoints() {
        return points;
    }

    public void setPoints(Double value) {
        points = value;
    }

    public Long getDeadline() {
        return deadline;
    }

    public void setDeadline(Long value) {
        deadline = value;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String value) {
        status = value;
    }

    public String getConstructorId() {
        return constructorId;
    }

    public void setConstructorId(String value) {
        constructorId = value;
    }

    public String getSideAId() {
        return sideAId;
    }

    public String getSideATitle() {
        return sideATitle;
    }

    public String getSideBId() {
        return sideBId;
    }

    public String getSideBTitle() {
        return sideBTitle;
    }

    public void setSideAId(String sideAId) {
        this.sideAId = sideAId;
    }

    public void setSideATitle(String sideATitle) {
        this.sideATitle = sideATitle;
    }

    public void setSideBId(String sideBId) {
        this.sideBId = sideBId;
    }

    public void setSideBTitle(String sideBTitle) {
        this.sideBTitle = sideBTitle;
    }

    public boolean isWeekend() {
        return "weekend".equals(category);
    }

    public boolean isClosed() {
        return "closed".equals(status);
    }

    public boolean isHeadToHead() {
        return "race_head_to_head".equals(predictionType)
                || "qualifying_head_to_head".equals(predictionType)
                || "team_points_head_to_head".equals(predictionType);
    }

    public boolean isBooleanPrediction() {
        return "boolean".equals(optionType);
    }

    public String getLocalizedTitle() {
        return localized(title, predictionId);
    }

    public String getLocalizedDescription() {
        return localized(description, "");
    }

    private String localized(
            LocalizedText value,
            String fallback
    ) {
        if (value == null) {
            return fallback;
        }

        boolean russian = "ru".equals(
                java.util.Locale.getDefault().getLanguage()
        );

        String result = russian ? value.getRu() : value.getEn();

        if (result == null || result.trim().isEmpty()) {
            result = russian ? value.getEn() : value.getRu();
        }

        return result == null ? fallback : result;
    }
}
