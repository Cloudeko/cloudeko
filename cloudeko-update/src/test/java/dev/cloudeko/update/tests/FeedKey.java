package dev.cloudeko.update.tests;

import io.vertx.core.buffer.Buffer;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.util.Arrays;
import java.util.Base64;

final class FeedKey {

  private final KeyPair keyPair;

  FeedKey() throws GeneralSecurityException {
    keyPair = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
  }

  byte[] getRawPublicKey() {
    byte[] encoded = keyPair.getPublic().getEncoded();
    return Arrays.copyOfRange(encoded, encoded.length - 32, encoded.length);
  }

  String getKey() {
    return "ed25519:" + Base64.getEncoder().encodeToString(getRawPublicKey());
  }

  Buffer sign(Buffer content) throws GeneralSecurityException {
    Signature signature = Signature.getInstance("Ed25519");
    signature.initSign(keyPair.getPrivate());
    signature.update(content.getBytes());
    return Buffer.buffer(Base64.getEncoder().encodeToString(signature.sign()));
  }
}
