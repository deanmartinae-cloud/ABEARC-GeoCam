package ph.gov.davaocity.geocamera;

final class ZoningMetadata {
    final String zoning;
    final String facingZoning;
    final String locationZoning;

    private ZoningMetadata(String zoning, String facingZoning, String locationZoning) {
        this.zoning = zoning;
        this.facingZoning = facingZoning;
        this.locationZoning = locationZoning;
    }

    static ZoningMetadata parse(String text) {
        String zoning = "";
        String facing = "";
        String location = "";
        if (text != null) {
            String pending = "";
            for (String rawLine : text.split("\\n")) {
                String line = rawLine == null ? "" : rawLine.trim();
                if (!pending.isEmpty() && !line.isEmpty() && !line.contains(":")) {
                    if ("Facing Zoning:".equals(pending) && facing.isEmpty()) facing = line;
                    else if ("Location Zoning:".equals(pending) && location.isEmpty()) location = line;
                    else if ("Zoning:".equals(pending) && zoning.isEmpty()) zoning = line;
                    pending = "";
                    continue;
                }
                pending = "";
                if (line.startsWith("Facing Zoning:")) {
                    facing = line.substring("Facing Zoning:".length()).trim();
                    if (facing.isEmpty()) pending = "Facing Zoning:";
                } else if (line.startsWith("Location Zoning:")) {
                    location = line.substring("Location Zoning:".length()).trim();
                    if (location.isEmpty()) pending = "Location Zoning:";
                } else if (line.startsWith("Zoning:")) {
                    zoning = line.substring("Zoning:".length()).trim();
                    if (zoning.isEmpty()) pending = "Zoning:";
                }
            }
        }
        return new ZoningMetadata(zoning, facing, location);
    }
}
