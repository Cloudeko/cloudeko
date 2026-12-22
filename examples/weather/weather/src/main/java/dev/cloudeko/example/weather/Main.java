package dev.cloudeko.example.weather;

import dev.cloudeko.pubsub.client.BrokerDriver;
import dev.cloudeko.pubsub.client.PubSubBroker;
import dev.cloudeko.pubsub.client.PubSubClient;
import dev.cloudeko.pubsub.client.PubSubClientOptions;
import dev.cloudeko.state.client.ConnectOptions;
import dev.cloudeko.state.client.StateClient;
import dev.cloudeko.state.client.StateClientOptions;
import dev.cloudeko.state.client.StateStore;
import dev.cloudeko.state.client.StoreDriver;
import io.vertx.core.CompositeFuture;
import io.vertx.core.Future;
import io.vertx.core.Vertx;
import java.time.Clock;
import java.util.Map;

public final class Main {

  private static final String STORE = "forecasts";
  private static final String BROKER = "weather";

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
    UnitSystem units = UnitSystem.fromVariable(getVariable("WEATHER_UNITS"));
    String upstream = getVariable("WEATHER_UPSTREAM");
    String stateSocket = getVariable("STATE_SOCKET");
    String pubSubSocket = getVariable("PUBSUB_SOCKET");

    Vertx vertx = Vertx.vertx();
    Runtime.getRuntime().addShutdownHook(new Thread(() -> {
      vertx.close().await();
      System.out.println("Weather " + version + " stopped.");
    }));
    StateClient stateClient = StateClient.create(vertx, new StateClientOptions().setSocket(stateSocket));
    PubSubClient pubSubClient = PubSubClient.create(vertx, new PubSubClientOptions().setSocket(pubSubSocket));
    Future<StateStore> store = stateClient.connect(STORE, new ConnectOptions().setDriver(StoreDriver.MEMORY));
    Future<PubSubBroker> broker = pubSubClient.connect(BROKER, new dev.cloudeko.pubsub.client.ConnectOptions()
        .setDriver(BrokerDriver.MEMORY));
    ForecastClient client = new ForecastClient(vertx.createHttpClient(), upstream, units, Clock.systemUTC());
    Future<CompositeFuture> connections = Future.all(store, broker);
    Future<String> deployment = connections.compose(_ -> vertx.deployVerticle(new WeatherServer(port, version,
        new ForecastCache(client, store.result(), broker.result()), broker.result())));
    try {
      deployment.await();
    } catch (Exception e) {
      System.err.println("Weather cannot start: " + e.getMessage());
      System.exit(1);
    }
    System.out.println("Weather " + version + " serves weather.v1.WeatherService on port " + port + ", with " + units
        + " units from " + upstream + ", store '" + STORE + "' on " + stateSocket + " and broker '" + BROKER + "' on "
        + pubSubSocket + ".");
  }

  private String getVariable(String name) {
    String value = environment.get(name);
    if (value == null || value.isEmpty()) {
      throw new IllegalArgumentException("Variable '" + name + "' is not set.");
    }
    return value;
  }
}
