package dev.cloudeko.example.weather;

import java.math.BigDecimal;

record Place(BigDecimal latitude, BigDecimal longitude) {

  private static final BigDecimal MAXIMUM_LATITUDE = BigDecimal.valueOf(90);
  private static final BigDecimal MAXIMUM_LONGITUDE = BigDecimal.valueOf(180);

  Place {
    if (latitude.abs().compareTo(MAXIMUM_LATITUDE) > 0) {
      throw new IllegalArgumentException("Latitude '" + latitude.toPlainString() + "' is not from -90 to 90.");
    }
    if (longitude.abs().compareTo(MAXIMUM_LONGITUDE) > 0) {
      throw new IllegalArgumentException("Longitude '" + longitude.toPlainString() + "' is not from -180 to 180.");
    }
    latitude = latitude.stripTrailingZeros();
    longitude = longitude.stripTrailingZeros();
  }

  Place(double latitude, double longitude) {
    if (!Double.isFinite(latitude)) {
      throw new IllegalArgumentException("Latitude '" + latitude + "' is not a number of degrees, such as 50.08.");
    }
    if (!Double.isFinite(longitude)) {
      throw new IllegalArgumentException("Longitude '" + longitude + "' is not a number of degrees, such as 14.42.");
    }
    this(BigDecimal.valueOf(latitude), BigDecimal.valueOf(longitude));
  }

  String toKey() {
    return latitude.toPlainString() + "/" + longitude.toPlainString();
  }
}
