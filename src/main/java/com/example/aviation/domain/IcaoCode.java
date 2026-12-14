package com.example.aviation.domain;

import java.util.Locale;
import java.util.regex.Pattern;

/** The four-character identifier by which an Airport is looked up, always in upper case. */
public record IcaoCode(String value) {

    private static final Pattern FORMAT = Pattern.compile("^[A-Za-z0-9]{4}$");

    /** @throws InvalidIcaoCodeException when the value is not exactly four letters or digits */
    public IcaoCode {
        if (value == null || !FORMAT.matcher(value).matches()) {
            throw new InvalidIcaoCodeException();
        }
        value = value.toUpperCase(Locale.ROOT);
    }
}
