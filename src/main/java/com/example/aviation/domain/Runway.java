package com.example.aviation.domain;

/** A Runway. Length and width are in feet and null when the Airport Provider's dimensions are unreadable. */
public record Runway(String designator, Integer lengthFeet, Integer widthFeet, Surface surface) {
}
