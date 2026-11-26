# Setup — MockOra

## Prerequisites

- Java 25
- Maven 3.x

## Start the server

```bash
mvn spring-boot:run
```

Server starts on `http://localhost:9090`.

## Run tests

```bash
mvn test
```

## Configuration

Edit `src/main/resources/application.properties` before starting:

| Property | Description |
|---|---|
| `spring.datasource.url` | SQLite file path. Default: `./mockora.db` (created next to the project). |
| `mockora.upstream.base-url` | TripPin session URL. Visit `https://services.odata.org/TripPinRESTierService/` in a browser to get a fresh session segment, then replace `<SESSION>`. |
| `server.port` | Default: `9090`. |
