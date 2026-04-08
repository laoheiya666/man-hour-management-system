package com.workhours.dto;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class AnnouncementUserReadRow {
    private LocalDateTime readAt;
    private Integer viewCount;
    private LocalDateTime lastViewAt;
    private LocalDateTime confirmedAt;
}
