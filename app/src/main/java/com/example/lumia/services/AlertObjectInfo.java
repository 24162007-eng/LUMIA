package com.example.lumia.services;

import android.graphics.Rect;

public class AlertObjectInfo {

    private final Rect boundingBox;
    private final String label;
    private final float confidence;

    // Kích thước khung hình đã xoay thẳng đứng.
    // boundingBox của ML Kit nằm trong hệ tọa độ này.
    private final int imageWidth;
    private final int imageHeight;

    public AlertObjectInfo(
            Rect boundingBox,
            String label,
            float confidence,
            int imageWidth,
            int imageHeight
    ) {
        this.boundingBox = new Rect(boundingBox);
        this.label = label;
        this.confidence = confidence;
        this.imageWidth = imageWidth;
        this.imageHeight = imageHeight;
    }

    public Rect getBoundingBox() {
        return new Rect(boundingBox);
    }

    public String getLabel() {
        return label;
    }

    public float getConfidence() {
        return confidence;
    }

    public int getImageWidth() {
        return imageWidth;
    }

    public int getImageHeight() {
        return imageHeight;
    }
}