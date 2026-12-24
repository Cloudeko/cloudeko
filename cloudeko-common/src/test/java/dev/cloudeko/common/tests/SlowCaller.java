package dev.cloudeko.common.tests;

import io.vertx.core.Future;
import io.vertx.core.Vertx;
import io.vertx.core.http.HttpClient;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.time.Duration;

final class SlowCaller implements InvocationHandler {

  private static final Duration TIMEOUT = Duration.ofSeconds(30);

  private final Vertx vertx;
  private final Object target;

  SlowCaller(Vertx vertx, Object target) {
    this.vertx = vertx;
    this.target = target;
  }

  <T> T as(Class<T> type) {
    return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] { type }, this));
  }

  @Override
  public Object invoke(Object proxy, Method method, Object[] arguments) throws Throwable {
    Object result;
    try {
      result = method.invoke(target, arguments);
    } catch (InvocationTargetException e) {
      throw e.getCause();
    }
    vertx.timer(50).await(TIMEOUT);
    return result instanceof HttpClient || result instanceof Future
        ? new SlowCaller(vertx, result).as(method.getReturnType())
        : result;
  }
}
