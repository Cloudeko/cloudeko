package dev.cloudeko.example.weather;

import dev.cloudeko.example.weather.v1.Forecast;
import dev.cloudeko.example.weather.v1.GetForecastRequest;
import io.vertx.core.Future;
import io.vertx.core.Handler;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.server.GrpcServerRequest;
import io.vertx.grpc.server.GrpcServerResponse;

final class GetForecastHandler implements Handler<GrpcServerRequest<GetForecastRequest, Forecast>> {

  private final ForecastCache forecasts;
  private final String version;

  GetForecastHandler(ForecastCache forecasts, String version) {
    this.forecasts = forecasts;
    this.version = version;
  }

  @Override
  public void handle(GrpcServerRequest<GetForecastRequest, Forecast> grpcRequest) {
    GrpcServerResponse<GetForecastRequest, Forecast> response = grpcRequest.response();
    grpcRequest.handler(request -> {
      if (!request.hasLatitude() || !request.hasLongitude()) {
        String field = request.hasLatitude() ? "longitude" : "latitude";
        response.status(GrpcStatus.INVALID_ARGUMENT).statusMessage("Field '" + field + "' is missing.").end();
        return;
      }
      Place place;
      try {
        place = new Place(request.getLatitude(), request.getLongitude());
      } catch (IllegalArgumentException e) {
        response.status(GrpcStatus.INVALID_ARGUMENT).statusMessage(e.getMessage()).end();
        return;
      }
      forecasts.getForecast(place).transform(forecast -> forecast.succeeded()
          ? response.end(forecast.result().toBuilder().setServiceVersion(version)
              .setServiceProcessId(ProcessHandle.current().pid()).build())
          : response.status(GrpcStatus.UNAVAILABLE).statusMessage(forecast.cause().getMessage()).end());
    });
  }
}
