package com.pennypilot.dto;

/** Observation review status; never proof of bank settlement. */
public enum UpiCaptureStatus {
    PENDING_REVIEW,
    POSSIBLE_DUPLICATE,
    CONFIRMED,
    DISMISSED
}
