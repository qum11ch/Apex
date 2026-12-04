package com.example.f1app;

/**
 * The statistics of one user: userPredictionStats/{uid}.
 *
 * The fields hold the value as the database has it (a number, a text, anything), so reading the
 * node with getValue(userPredictionStats.class) never throws on a wrong type. The getters turn the
 * value into a number through safeValue: a value that is not a number gives null.
 */
public class userPredictionStats {

    private Object totalPoints;
    private Object predictionsCount;
    private Object correctPredictions;
    private Object incorrectPredictions;
    private Object pendingPredictions;
    private Object tiePredictions;

    public userPredictionStats() {
    }

    userPredictionStats(Object totalPoints, Object predictionsCount, Object correctPredictions,
                        Object incorrectPredictions, Object pendingPredictions,
                        Object tiePredictions) {
        this.totalPoints = totalPoints;
        this.predictionsCount = predictionsCount;
        this.correctPredictions = correctPredictions;
        this.incorrectPredictions = incorrectPredictions;
        this.pendingPredictions = pendingPredictions;
        this.tiePredictions = tiePredictions;
    }

    public Double getTotalPoints() {
        return safeValue.doubleValue(totalPoints);
    }

    public Long getPredictionsCount() {
        return safeValue.longValue(predictionsCount);
    }

    public Long getTiePredictions() {
        return safeValue.longValue(tiePredictions);
    }

    public Long getCorrectPredictions() {
        return safeValue.longValue(correctPredictions);
    }

    public Long getIncorrectPredictions() {
        return safeValue.longValue(incorrectPredictions);
    }

    public Long getPendingPredictions() {
        return safeValue.longValue(pendingPredictions);
    }
}
