# Airport data is reached through an AirportProvider port

The service must not be tightly coupled to aviationweather.gov, which may be unstable or replaced. The domain defines an `AirportProvider` port (`Optional<Airport> findByIcao(IcaoCode)`) and aviationweather.gov is one adapter behind it, with its own DTOs and mapper; no provider type leaks past the adapter. Adding or swapping a provider means writing a new adapter, not touching the API or domain layers.
