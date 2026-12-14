package com.example.aviation.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class IcaoCodeTest {

    @ParameterizedTest
    @ValueSource(strings = {"KJFK", "SBGR", "K1A5", "0000"})
    void acceptsFourLettersOrDigits(String code) {
        assertThat(new IcaoCode(code).value()).isEqualTo(code);
    }

    @Test
    void normalisesLowerCaseToUpperCase() {
        assertThat(new IcaoCode("kJfk").value()).isEqualTo("KJFK");
    }

    @ParameterizedTest
    @ValueSource(strings = {"K", "KJF", "KJFKX", "KJFKKJFK"})
    void rejectsTheWrongLength(String code) {
        assertThatThrownBy(() -> new IcaoCode(code)).isInstanceOf(InvalidIcaoCodeException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"KJ-K", "KJ K", "KJF_", "KJF.", "ÄJFK", "ＫＪＦＫ", "١٢٣٤", " KJFK", "KJFK\n"})
    void rejectsIllegalCharacters(String code) {
        assertThatThrownBy(() -> new IcaoCode(code)).isInstanceOf(InvalidIcaoCodeException.class);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"    ", "\t\t\t\t"})
    void rejectsNullAndBlankInput(String code) {
        assertThatThrownBy(() -> new IcaoCode(code)).isInstanceOf(InvalidIcaoCodeException.class);
    }
}
