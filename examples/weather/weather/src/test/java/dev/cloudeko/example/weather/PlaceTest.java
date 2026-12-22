package dev.cloudeko.example.weather;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class PlaceTest {

  @ParameterizedTest(name = "{0}, {1}")
  @CsvSource(delimiter = '|', textBlock = """
      50.08   | 14.42   | 50.08/14.42
      50.080  | 14.4200 | 50.08/14.42
      -33.87  | 151.21  | -33.87/151.21
      0       | -0.0    | 0/0
      90      | 180     | 90/180
      -90     | -180    | -90/-180
      7       | 100.0   | 7/100
      0.00001 | 1.5     | 0.00001/1.5
      1e1     | 1.25e2  | 10/125
      """)
  void readsThePlaceAndItsKey(double latitude, double longitude, String key) {
    assertThat(new Place(latitude, longitude).toKey()).isEqualTo(key);
  }

  @ParameterizedTest(name = "{0}, {1}")
  @CsvSource(delimiter = '|', textBlock = """
      NaN       | 14.42     | Latitude 'NaN' is not a number of degrees, such as 50.08.
      Infinity  | 14.42     | Latitude 'Infinity' is not a number of degrees, such as 50.08.
      50.08     | NaN       | Longitude 'NaN' is not a number of degrees, such as 14.42.
      50.08     | -Infinity | Longitude '-Infinity' is not a number of degrees, such as 14.42.
      90.01     | 14.42     | Latitude '90.01' is not from -90 to 90.
      -91       | 14.42     | Latitude '-91.0' is not from -90 to 90.
      50.08     | 180.5     | Longitude '180.5' is not from -180 to 180.
      50.08     | -200      | Longitude '-200.0' is not from -180 to 180.
      """)
  void refusesAPlaceThatIsNotOnEarth(double latitude, double longitude, String message) {
    assertThatThrownBy(() -> new Place(latitude, longitude)).isInstanceOf(IllegalArgumentException.class)
        .hasMessage(message);
  }

  @Test
  void refusesAPlaceThatIsNotOnEarthInDecimals() {
    assertThatThrownBy(() -> new Place(new BigDecimal("90.0000001"), BigDecimal.ONE)).isInstanceOf(
        IllegalArgumentException.class).hasMessage("Latitude '90.0000001' is not from -90 to 90.");
  }

  @ParameterizedTest(name = "{0}")
  @CsvSource(delimiter = '|', textBlock = """
      50.08  | 50.080
      -0     | 0.000
      """)
  void comparesWithoutTrailingZeros(double first, double second) {
    assertThat(new Place(first, 1)).isEqualTo(new Place(second, 1.0));
  }
}
