package ph.gov.davaocity.geocamera;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class TopographicTileMathTest {
    @Test
    public void decodesTerrariumElevation() {
        assertEquals(0.0, TopographicTileMath.elevationMetres(128, 0, 0), 0.001);
        assertEquals(123.5, TopographicTileMath.elevationMetres(128, 123, 128), 0.001);
        assertEquals(-10.0, TopographicTileMath.elevationMetres(127, 246, 0), 0.001);
    }

    @Test
    public void tileBoundsContainDavaoCoverage() {
        assertEquals(125.15625, TopographicTileMath.tileLongitude(3472, 12), 0.000001);
        assertEquals(125.771484, TopographicTileMath.tileLongitude(3479, 12), 0.000001);
        assertEquals(7.623887, TopographicTileMath.tileLatitude(1961, 12), 0.000001);
        assertEquals(6.926427, TopographicTileMath.tileLatitude(1969, 12), 0.000001);
    }
}
