package com.example.aviation.provider.aviationweather;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** A runway as aviationweather.gov describes it: {@code dimension} is {@code <length>x<width>} in feet. */
@JsonIgnoreProperties(ignoreUnknown = true)
record AviationWeatherRunway(String id, String dimension, String surface) {
}
