# Aviation API Wrapper

A service that answers "what is this airport?" for a single ICAO code, sourcing the data from an external aviation data provider.

## Language

**ICAO Code**:
The four-character alphanumeric identifier assigned to an aerodrome by the International Civil Aviation Organization (e.g. `KJFK`, `SBGR`). The only key by which an Airport is looked up.
_Avoid_: airport id, station id, ident

**IATA Code**:
The optional three-letter identifier assigned by the International Air Transport Association, used in ticketing (e.g. `JFK`). Many aerodromes have none.
_Avoid_: airport code, short code

**Airport**:
An aerodrome identified by an ICAO Code, described by its name, Location and Runways.
_Avoid_: station, aerodrome, facility

**Location**:
Where an Airport sits: latitude, longitude, elevation above sea level, country and region.
_Avoid_: position, coordinates, address

**Runway**:
A defined strip at an Airport for take-off and landing, identified by its Designator and described by its length, width and surface.
_Avoid_: strip, rwy

**Designator**:
The name of a Runway formed from its magnetic headings at each end (e.g. `04L/22R`).
_Avoid_: runway id, runway number

**Airport Provider**:
An external source of Airport data. The service depends on the concept, not on any specific provider; aviationweather.gov is the first one.
_Avoid_: upstream, data source, vendor, backend

**Last-known-good store**:
The Airports the Airport Provider found recently, kept apart from the cache and for longer, and read only when the Airport Provider fails.
_Avoid_: fallback cache, backup cache, stale cache

**Stale**:
Said of an Airport answered from the last-known-good store because the Airport Provider failed; the response carries `X-Data-Stale: true`. Its opposite, fresh, means answered by the Airport Provider or from the cache.
_Avoid_: cached, outdated, degraded
