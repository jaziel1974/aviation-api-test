package com.example.aviation.domain;

import java.util.Optional;

/** Port to an external source of Airport data (ADR-0001). Empty means the Airport Provider has no such Airport. */
public interface AirportProvider {

    Optional<Airport> findByIcao(IcaoCode icaoCode);
}
