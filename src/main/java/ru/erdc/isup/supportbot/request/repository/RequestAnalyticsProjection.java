package ru.erdc.isup.supportbot.request.repository;

/** Агрегаты подтверждённых обращений за три периода. */
public interface RequestAnalyticsProjection {
    long getAllBugReports();
    long getAllEscalations();
    long getLast24BugReports();
    long getLast24Escalations();
    long getLast30BugReports();
    long getLast30Escalations();
}
