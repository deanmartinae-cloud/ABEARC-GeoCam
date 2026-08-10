# Directional Zoning Test Guide

## Test controls

The simulator is disabled and hidden by default. Open Settings > ABEDGeoCam,
tap the GeoCamera row under About ten times, return to the main Settings page,
then open Debug Settings and enable GPS simulation buttons. Wait for one real
GPS fix before pressing a simulator button. Disable the GPS simulation switch
to restore the newest real GPS fix and live compass input immediately.

| Control | Simulated change |
| --- | --- |
| Up | 2 metres north |
| Down | 2 metres south |
| Left | 2 metres west |
| Right | 2 metres east |
| Rotate left | Bearing 5 degrees counterclockwise |
| Rotate right | Bearing 5 degrees clockwise |

The simulator fixes accuracy at 1 metre and sends every step through the normal
zoning detector and map update path. Photo capture is disabled while simulation
is active so test coordinates cannot be stamped onto a saved photo.

## Conditions for a facing-zone result

All these conditions must pass:

1. Directional Zoning is enabled in Settings.
2. The simulated point is inside Davao City coverage and intersects a zoning polygon.
3. GPS accuracy is 10 metres or better. The simulator supplies 1 metre.
4. The current point is inside Utilities, Transportation, and Services Zone (UTSZ). Facing Zoning stops immediately after the point enters a non-road zoning polygon.
5. A stable bearing is available. Live sensors require at least 5 samples spanning 500 milliseconds inside a 750-millisecond window, with no sample more than 15 degrees from the average. Simulator bearings are immediately stable.
6. The center ray follows the stable camera bearing directly; road direction and angle are not used.
7. The center ray traces exact polygon boundaries and selects the first zoning directly beyond the road, including thin zones. Rays at -10, -5, +5, and +10 degrees provide a 3-vote fallback only when the center ray finds no polygon.
8. Detection stops if no non-road zoning polygon is found within 20 metres beyond the first road boundary exit.
9. An asynchronous result is accepted only when it is no more than 2 seconds old, the point moved no more than 1 metre, and the bearing changed no more than 15 degrees during the lookup. Stale results immediately trigger a lookup for the newest fix.

## Suggested checks

1. Start near a mapped road and use the arrows until Location Zoning becomes UTSZ. Expected: only `Facing Zoning` is shown in the live overlay.
2. Rotate toward any side or direction. Expected: the first non-road zoning directly along the camera bearing appears if it is within 20 metres beyond the road edge.
3. Point along a long section of road. Expected: Facing Zoning shows `Utilities, Transportation, and Services Zone` when no non-road zoning is reached within the 20-metre limit.
4. Rotate 180 degrees to face the opposite side. Expected: the zone on that side appears.
5. Move across a road edge in 2-metre steps. Expected: the display returns to normal Location Zoning as soon as the point enters the adjacent non-road polygon.
6. Test an intersection, curved road, and unusually wide road. Expected: either a correct facing zone or a clear detection status, never a stale zone from the previous position.

## Status guide

| Display | Meaning |
| --- | --- |
| Waiting for better GPS accuracy | Accuracy is worse than 10 metres. |
| Hold camera steady | No stable live-sensor bearing is available. |
| Detecting... | No adjacent zone has received enough ray agreement yet. |
| No zoning polygon found at this location | The point does not intersect the zoning dataset. |
| Not in Davao City | The point is outside the supported coverage. |
| Zoning database unavailable | The offline zoning database could not be read. |

## Map preloading

Bounded preloading is useful; preloading the whole zoning map is not. The map
already loads geometry off the UI thread, caches recently used features, and
loads beyond the visible viewport (including the larger diagonal area needed by
heading-up rotation). Loading every polygon would increase startup time and RAM
use. Further tuning should be based on profiling and should keep the current
nearby-viewport cache rather than loading the complete database.
