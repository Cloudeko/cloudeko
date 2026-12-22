package dev.cloudeko.runtime.kms.impl;

import com.google.protobuf.ByteString;
import dev.cloudeko.kms.api.v1.DecryptRequest;
import dev.cloudeko.kms.api.v1.EncryptRequest;
import dev.cloudeko.kms.api.v1.KeyServiceGrpcClient;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.model.resource.Secret;
import dev.cloudeko.plan.ChangeAction;
import dev.cloudeko.runtime.ApplyRequest;
import dev.cloudeko.runtime.ApplyResponse;
import dev.cloudeko.runtime.DeleteRequest;
import dev.cloudeko.runtime.KeyCipher;
import dev.cloudeko.runtime.PlanRequest;
import dev.cloudeko.runtime.PlanResponse;
import dev.cloudeko.runtime.Provider;
import dev.cloudeko.runtime.ReadRequest;
import dev.cloudeko.runtime.ReadResponse;
import dev.cloudeko.runtime.SecretStore;
import dev.cloudeko.runtime.kms.SecretSpecification;
import dev.cloudeko.runtime.kms.SecretStatus;
import dev.cloudeko.runtime.kms.SecretType;
import io.vertx.core.Future;
import io.vertx.core.buffer.Buffer;
import java.util.List;

public final class SecretsProvider implements Provider<Secret, SecretSpecification, SecretStatus>, SecretStore, KeyCipher {

  private final SecretFile file;
  private final KeyServiceGrpcClient keyService;

  public SecretsProvider(SecretFile file, KeyServiceGrpcClient keyService) {
    this.file = file;
    this.keyService = keyService;
  }

  @Override
  public SecretType getType() {
    return new SecretType();
  }

  @Override
  public Future<PlanResponse<SecretStatus>> plan(PlanRequest<SecretSpecification, SecretStatus> request) {
    ChangeAction action = request.getPrior() == null ? ChangeAction.CREATE
        : request.getChangedKeys().isEmpty() ? null : ChangeAction.UPDATE;
    return readValue(request.getAddress()).map(status -> new PlanResponse<SecretStatus>().setAction(action).setStatus(
        status));
  }

  @Override
  public Future<ApplyResponse<SecretStatus>> apply(ApplyRequest<SecretSpecification, SecretStatus> request) {
    return readValue(request.getAddress()).map(status -> new ApplyResponse<SecretStatus>().setStatus(status));
  }

  @Override
  public Future<ReadResponse<SecretStatus>> read(ReadRequest<SecretStatus> request) {
    return file.read(request.getAddress().getName()).map(value -> new ReadResponse<SecretStatus>().setStatus(
        value == null ? null : new SecretStatus().setValue(value.toString())));
  }

  @Override
  public Future<Void> delete(DeleteRequest<SecretStatus> request) {
    return file.delete(request.getAddress().getName());
  }

  @Override
  public Future<List<String>> getNames() {
    return file.getNames();
  }

  @Override
  public Future<Void> write(String name, Buffer value) {
    return file.write(name, value);
  }

  @Override
  public Future<Void> delete(String name) {
    return file.delete(name);
  }

  @Override
  public Future<Buffer> encrypt(Buffer key) {
    return keyService.encrypt(EncryptRequest.newBuilder().setPlaintext(ByteString.copyFrom(key.getBytes())).build()).map(
        encrypted -> Buffer.buffer(encrypted.getCiphertext().toByteArray()));
  }

  @Override
  public Future<Buffer> decrypt(Buffer ciphertext) {
    return keyService.decrypt(DecryptRequest.newBuilder().setCiphertext(ByteString.copyFrom(ciphertext.getBytes())).build())
        .map(decrypted -> Buffer.buffer(decrypted.getPlaintext().toByteArray()));
  }

  private Future<SecretStatus> readValue(ResourceAddress address) {
    String name = address.getName();
    return file.read(name).compose(value -> value == null ? Future.failedFuture(new IllegalStateException(address
        + " has no value. Set one with cloudeko secret set " + name + "."))
        : Future.succeededFuture(new SecretStatus().setValue(value.toString())));
  }
}
