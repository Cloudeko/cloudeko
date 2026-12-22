package dev.cloudeko.update.impl;

import io.vertx.core.Future;
import io.vertx.core.buffer.Buffer;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.HexFormat;

public final class FeedVerifier {

  private static final String PREFIX = "ed25519:";
  private static final byte[] X509_PREFIX = HexFormat.of().parseHex("302a300506032b6570032100");

  private final String key;

  public FeedVerifier(String key) {
    this.key = key;
  }

  public Future<Buffer> verify(String url, Buffer feed, Buffer signature) {
    try {
      Signature verifier = Signature.getInstance("Ed25519");
      verifier.initVerify(publicKey());
      verifier.update(feed.getBytes());
      if (verifier.verify(Base64.getDecoder().decode(signature.toString().strip()))) {
        return Future.succeededFuture(feed);
      }
      return Future.failedFuture(new GeneralSecurityException("The signature of the update feed " + url
          + " does not match the key of updates."));
    } catch (GeneralSecurityException | IllegalArgumentException e) {
      return Future.failedFuture(new GeneralSecurityException("The signature of the update feed " + url
          + " cannot be checked against the key of updates: " + e.getMessage(), e));
    }
  }

  private PublicKey publicKey() throws GeneralSecurityException {
    if (!key.startsWith(PREFIX)) {
      throw new GeneralSecurityException("the key does not start with " + PREFIX);
    }
    byte[] raw = Base64.getDecoder().decode(key.substring(PREFIX.length()));
    if (raw.length != 32) {
      throw new GeneralSecurityException("the key has " + raw.length + " bytes, and an ed25519 key has 32");
    }
    byte[] encoded = new byte[X509_PREFIX.length + raw.length];
    System.arraycopy(X509_PREFIX, 0, encoded, 0, X509_PREFIX.length);
    System.arraycopy(raw, 0, encoded, X509_PREFIX.length, raw.length);
    return KeyFactory.getInstance("Ed25519").generatePublic(new X509EncodedKeySpec(encoded));
  }
}
