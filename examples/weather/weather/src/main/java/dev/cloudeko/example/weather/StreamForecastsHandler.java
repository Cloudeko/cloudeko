package dev.cloudeko.example.weather;

import com.google.protobuf.InvalidProtocolBufferException;
import dev.cloudeko.example.weather.v1.Forecast;
import dev.cloudeko.example.weather.v1.StreamForecastsRequest;
import dev.cloudeko.pubsub.client.PubSubDelivery;
import io.vertx.core.Handler;
import io.vertx.grpc.server.GrpcServerRequest;
import io.vertx.grpc.server.GrpcServerResponse;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

final class StreamForecastsHandler implements Handler<GrpcServerRequest<StreamForecastsRequest, Forecast>> {

  private final String version;
  private final Set<GrpcServerResponse<StreamForecastsRequest, Forecast>> streams = new LinkedHashSet<>();

  StreamForecastsHandler(String version) {
    this.version = version;
  }

  @Override
  public void handle(GrpcServerRequest<StreamForecastsRequest, Forecast> grpcRequest) {
    GrpcServerResponse<StreamForecastsRequest, Forecast> response = grpcRequest.response();
    response.exceptionHandler(_ -> streams.remove(response));
    grpcRequest.handler(_ -> {
      streams.add(response);
      response.writeHead();
    });
  }

  void send(PubSubDelivery delivery) {
    String id = delivery.getEvent().getId();
    try {
      Forecast forecast = Forecast.parseFrom(delivery.getEvent().getData().getBytes()).toBuilder()
          .setServiceVersion(version).setServiceProcessId(ProcessHandle.current().pid()).build();
      List.copyOf(streams).forEach(stream -> stream.write(forecast).onFailure(_ -> streams.remove(stream)));
    } catch (InvalidProtocolBufferException e) {
      System.err.println("Weather skips event '" + id + "', which is not a forecast: " + e.getMessage());
    }
    delivery.acknowledge().onFailure(failure -> System.err.println("Weather cannot acknowledge event '" + id + "': "
        + failure.getMessage()));
  }
}
