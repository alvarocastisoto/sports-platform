package com.sportsplatform.trainingservice;

// Only these fixed identifiers are interpolated into SQL. All values use bound parameters.
enum OutboxStream {
    WORKOUT("workout", "training.workouts.v1", "training.outbox"),
    RUN("run", "training.runs.v1", "training.run.outbox");

    final String aggregates;
    final String idColumn;
    final String deletions;
    final String outbox;
    final String topic;
    final String metricPrefix;

    OutboxStream(String aggregate, String topic, String metricPrefix) {
        this.aggregates = aggregate + "s";
        this.idColumn = aggregate + "_id";
        this.deletions = aggregate + "_deletions";
        this.outbox = aggregate + "_outbox";
        this.topic = topic;
        this.metricPrefix = metricPrefix;
    }
}
