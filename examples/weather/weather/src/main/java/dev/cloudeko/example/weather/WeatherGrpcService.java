package dev.cloudeko.example.weather;

import com.google.protobuf.Descriptors.ServiceDescriptor;
import dev.cloudeko.example.weather.v1.WeatherServiceGrpcService;
import io.vertx.core.Handler;
import io.vertx.grpc.common.ServiceMethod;
import io.vertx.grpc.common.ServiceName;
import io.vertx.grpc.server.GrpcServerRequest;
import io.vertx.grpc.server.Service;
import java.util.List;

final class WeatherGrpcService implements Service {

  private final GetForecastHandler getForecast;
  private final StreamForecastsHandler streamForecasts;

  WeatherGrpcService(GetForecastHandler getForecast, StreamForecastsHandler streamForecasts) {
    this.getForecast = getForecast;
    this.streamForecasts = streamForecasts;
  }

  @Override
  public ServiceName name() {
    return WeatherServiceGrpcService.SERVICE_NAME;
  }

  @Override
  public ServiceDescriptor descriptor() {
    return WeatherServiceGrpcService.SERVICE_DESCRIPTOR;
  }

  @Override
  public List<ServiceMethod<?, ?>> methods() {
    return WeatherServiceGrpcService.all();
  }

  @Override
  @SuppressWarnings("unchecked")
  public <Request, Response> Handler<GrpcServerRequest<Request, Response>> handler(
      ServiceMethod<Request, Response> method) {
    Handler<?> handler = switch (method.methodName()) {
      case "GetForecast" -> getForecast;
      case "StreamForecasts" -> streamForecasts;
      default -> throw new IllegalArgumentException("The service has no method '" + method.methodName() + "'.");
    };
    return (Handler<GrpcServerRequest<Request, Response>>) handler;
  }
}
