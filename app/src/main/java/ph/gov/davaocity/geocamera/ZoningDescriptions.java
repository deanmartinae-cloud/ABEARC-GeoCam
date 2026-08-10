package ph.gov.davaocity.geocamera;

import java.util.Locale;

final class ZoningDescriptions {
    private ZoningDescriptions() {}

    static String describe(String zone) {
        if (zone == null) return "Location is outside the loaded zoning data or classification is unavailable.";
        String z = zone.trim().toLowerCase(Locale.US)
                .replace("\u2013", "-")
                .replace("\u2014", "-");
        if (z.contains("agri-industrial")) return "Areas intended for agriculture-related industries such as processing, packing, storage, cold chain, consolidation, and value-adding of agricultural products.";
        if (z.contains("aquaculture")) return "Water or coastal/inland areas intended for fishponds, fish cages, aquaculture, mariculture, and related fisheries production.";
        if (z.contains("buffer") || z.contains("greenbelt")) return "Open or vegetated areas used as separation, protection, transition, or environmental buffer between incompatible land uses or sensitive areas.";
        if (z.contains("commercial-1")) return "Low-intensity or neighborhood commercial areas intended for small-scale retail, services, convenience stores, and daily community needs.";
        if (z.contains("commercial-2")) return "Medium-intensity commercial areas intended for district-level trade, offices, services, markets, restaurants, and mixed commercial activity.";
        if (z.contains("commercial-3")) return "High-intensity commercial areas intended for major business centers, large commercial establishments, offices, malls, hotels, and intensive urban commerce.";
        if (z.contains("general commercial") || (z.contains("commercial") && !z.contains("-") && !z.contains("agri"))) return "Areas intended for business, trade, retail, offices, services, markets, and commercial activities.";
        if (z.contains("cemetery") || z.contains("memorial")) return "Areas intended for cemeteries, memorial parks, columbaria, burial grounds, and related facilities.";
        if (z.contains("critical watershed")) return "Environmentally critical watershed areas intended for strict protection, water resource conservation, and restriction of incompatible development.";
        if (z.contains("industrial-1")) return "Light industrial areas intended for low-impact manufacturing, assembly, repair, warehousing, and production activities with minimal nuisance.";
        if (z.contains("industrial-2")) return "Medium industrial areas intended for moderate-impact manufacturing, processing, fabrication, storage, logistics, and related industrial uses.";
        if (z.contains("industrial-3")) return "Heavy industrial areas intended for large-scale, high-impact, or intensive manufacturing and processing activities requiring greater separation from sensitive uses.";
        if (z.contains("general industrial")) return "Areas intended for manufacturing, processing, warehousing, fabrication, and other industrial activities.";
        if (z.contains("special institutional")) return "Areas intended for special institutional uses with citywide or special functions, such as large campuses, major government facilities, or specialized public institutions.";
        if (z.contains("institutional")) return "Areas intended for government, education, health, religious, civic, cultural, and institutional facilities.";
        if (z.contains("mangrove")) return "Coastal or estuarine mangrove areas intended for mangrove protection, rehabilitation, conservation, and compatible ecological activities.";
        if (z.contains("open space") || z.contains("easement")) return "Areas reserved for legal easements, waterways, drainage, public open spaces, setbacks, and areas where development is limited.";
        if (z.contains("parks") || z.contains("recreation")) return "Areas intended for parks, playgrounds, sports, recreation, leisure, public green spaces, and related facilities.";
        if (z.contains("production agricultural")) return "Agricultural production areas intended for crops, livestock, poultry, orchards, plantations, nurseries, and other productive agricultural uses.";
        if (z.contains("production forest")) return "Forestland areas intended for regulated production forestry, agroforestry, timber/non-timber forest products, and compatible forest-based livelihood.";
        if (z.contains("protected agricultural")) return "Agricultural areas with protection value, where agricultural use may continue but conversion or incompatible development is restricted.";
        if (z.contains("protection forest")) return "Forest areas intended mainly for conservation, biodiversity protection, watershed protection, slope stabilization, and restricted development.";
        if (z.contains("forest and forestland")) return "Forestlands and forest-related areas intended for forest protection, conservation, production forestry, and ecological management.";
        if (z.contains("residential-1")) return "Low-density residential areas intended mainly for single-detached dwellings and low-intensity neighborhood residential use.";
        if (z.contains("residential-3")) return "High-density residential areas intended for apartments, multi-family dwellings, townhouses, dormitories, and more intensive residential development.";
        if (z.contains("socialized housing")) return "Areas intended for socialized housing, resettlement, and housing programs for low-income, underprivileged, or homeless beneficiaries.";
        if (z.contains("general residential") || z.contains("residential")) return "Areas intended mainly for dwelling, housing, subdivision, apartments, and neighborhood-level support uses.";
        if (z.contains("river") || z.contains("creek") || z.contains("lake")) return "Rivers, creeks, lakes, and associated water bodies intended for water flow, drainage, ecological protection, easement control, and compatible uses.";
        if (z.contains("production water")) return "Water-related areas intended for productive uses such as aquaculture, fisheries, and other water-based livelihood activities.";
        if (z.contains("protected water")) return "Water bodies and water-related areas intended for conservation, protection, ecological preservation, and restricted use.";
        if (z.contains("wetlands") || z.contains("wetland")) return "Wetland areas intended for conservation, flood storage, habitat protection, water retention, ecological services, and restricted compatible use.";
        if (z.contains("tourism")) return "Areas identified for tourism activities, tourism facilities, attractions, accommodations, and related support development.";
        if (z.contains("urban ecological")) return "Areas intended for urban greening, ecological improvement, climate adaptation, flood mitigation, and environmental enhancement.";
        if (z.contains("utilities") || z.contains("transportation") || z.contains("services")) return "Areas intended for roads, terminals, utilities, power, water, communication, transport, service facilities, and related infrastructure.";
        if (z.contains("waste")) return "Areas intended for solid waste management, treatment, recovery, recycling, utilization, disposal, and related environmental facilities.";
        if (z.contains("agricultural")) return "Areas intended primarily for crop production, livestock, poultry, fisheries-related agriculture, agroforestry, and other farming activities.";
        if (z.contains("unknown") || z.contains("unclassified") || z.contains("not in davao")) return "Location is outside the loaded zoning data or classification is unavailable.";
        return "General zoning classification used for land use guidance under the Davao City zoning system.";
    }
}
