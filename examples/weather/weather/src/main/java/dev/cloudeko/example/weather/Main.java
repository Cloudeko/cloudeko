package dev.cloudeko.example.weather;

import io.vertx.core.Vertx;
import java.util.Map;

/**
 * Runs the weather service, or with the argument {@code migrate}, its migration, which exits when it is done. The
 * service never migrates when it starts.
 *
 * <p>
 * The service reads three variables: {@code PORT}, the port to listen on, {@code WEATHER_UNITS}, {@code metric} or
 * {@code imperial}, and {@code WEATHER_UPSTREAM}, the address of the Open-Meteo API. It reports the version of its
 * jar.
 */
public final class Main {

  private final Map<String, String> environment;

  private Main(Map<String, String> environment) {
    this.environment = environment;
  }

  public static void main(String[] arguments) {
    Main main = new Main(System.getenv());
    try {
      if (arguments.length == 1 && arguments[0].equals("migrate")) {
        main.migrate();
      } else if (arguments.length == 0) {
        main.serve();
      } else {
        throw new IllegalArgumentException("Usage: weather [migrate]");
      }
    } catch (IllegalArgumentException e) {
      System.err.println(e.getMessage());
      System.exit(1);
    }
  }

  private void migrate() {
    System.out.println("Migrated the weather database: the example has no tables to change.");
  }

  private void serve() {
    int port = Integer.parseInt(getVariable("PORT"));
    String version = String.valueOf(Main.class.getPackage().getImplementationVersion());
    Units units = Units.fromVariable(getVariable("WEATHER_UNITS"));
    String upstream = getVariable("WEATHER_UPSTREAM");

    Vertx vertx = Vertx.vertx();
    Runtime.getRuntime().addShutdownHook(new Thread(() -> {
      vertx.close().await();
      System.out.println("Weather " + version + " stopped.");
    }));
    Forecasts forecasts = new Forecasts(vertx.createHttpClient(), upstream, units);
    vertx.deployVerticle(new WeatherServer(port, version, forecasts)).onSuccess(_ -> System.out.println("Weather "
        + version + " listens on port " + port + ", with " + units + " units from " + upstream + "."))
        .onFailure(failure -> {
          System.err.println("Weather cannot listen on port " + port + ": " + failure.getMessage());
          System.exit(1);
        });
  }

  private String getVariable(String name) {
    String value = environment.get(name);
    if (value == null || value.isEmpty()) {
      throw new IllegalArgumentException("Variable '" + name + "' is not set.");
    }
    return value;
  }
}
