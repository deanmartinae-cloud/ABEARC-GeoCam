package ph.gov.davaocity.geocamera;

import android.content.SharedPreferences;

import org.json.JSONArray;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

final class FolderPreferences {
    static final String SAFE_DEFAULT = "General";
    private static final String LEGACY_DEFAULT = "DEFAULT";
    private static final String PREF_FOLDER_LIST = "FOLDER_CATEGORIES";
    private static final String PREF_DEFAULT_FOLDER = "DEFAULT_FOLDER_CATEGORY";

    private FolderPreferences() {}

    static List<String> getFolders(SharedPreferences prefs) {
        List<String> folders = new ArrayList<>();
        addUnique(folders, SAFE_DEFAULT);

        String saved = prefs.getString(PREF_FOLDER_LIST, "");
        if (saved != null && !saved.trim().isEmpty()) {
            try {
                JSONArray array = new JSONArray(saved);
                for (int i = 0; i < array.length(); i++) {
                    addUnique(folders, normalizeCategory(array.optString(i)));
                }
            } catch (Exception ignored) {
                // A malformed list must not prevent migration of the selected folder.
            }
        }

        String selected = normalizeCategory(prefs.getString(GeoUtils.PREF_FOLDER, SAFE_DEFAULT));
        String defaultFolder = normalizeCategory(prefs.getString(PREF_DEFAULT_FOLDER, SAFE_DEFAULT));
        if (selected.isEmpty()) selected = SAFE_DEFAULT;
        if (defaultFolder.isEmpty()) defaultFolder = SAFE_DEFAULT;
        addUnique(folders, selected);
        addUnique(folders, defaultFolder);
        saveFolders(prefs, folders);
        prefs.edit()
                .putString(GeoUtils.PREF_FOLDER, selected)
                .putString(PREF_DEFAULT_FOLDER, defaultFolder)
                .apply();
        return folders;
    }

    static String selectedFolder(SharedPreferences prefs) {
        String selected = normalizeCategory(prefs.getString(GeoUtils.PREF_FOLDER, SAFE_DEFAULT));
        return selected.isEmpty() ? SAFE_DEFAULT : selected;
    }

    static String defaultFolder(SharedPreferences prefs) {
        String folder = normalizeCategory(prefs.getString(PREF_DEFAULT_FOLDER, SAFE_DEFAULT));
        return folder.isEmpty() ? SAFE_DEFAULT : folder;
    }

    static boolean addFolder(SharedPreferences prefs, String rawName) {
        String name = normalizeCategory(rawName);
        if (name.isEmpty()) return false;
        List<String> folders = getFolders(prefs);
        if (containsIgnoreCase(folders, name)) return false;
        folders.add(name);
        saveFolders(prefs, folders);
        return true;
    }

    static void selectFolder(SharedPreferences prefs, String folder) {
        String name = normalizeCategory(folder);
        if (name.isEmpty()) name = SAFE_DEFAULT;
        List<String> folders = getFolders(prefs);
        addUnique(folders, name);
        saveFolders(prefs, folders);
        prefs.edit().putString(GeoUtils.PREF_FOLDER, name).apply();
    }

    static void setDefaultFolder(SharedPreferences prefs, String folder) {
        String name = normalizeCategory(folder);
        if (name.isEmpty()) name = SAFE_DEFAULT;
        List<String> folders = getFolders(prefs);
        addUnique(folders, name);
        saveFolders(prefs, folders);
        prefs.edit()
                .putString(PREF_DEFAULT_FOLDER, name)
                .putString(GeoUtils.PREF_FOLDER, name)
                .apply();
    }

    static boolean removeFolder(SharedPreferences prefs, String folder) {
        String name = normalizeCategory(folder);
        if (name.isEmpty() || SAFE_DEFAULT.equalsIgnoreCase(name)) return false;

        List<String> folders = getFolders(prefs);
        boolean removed = false;
        for (int i = folders.size() - 1; i >= 0; i--) {
            if (folders.get(i).equalsIgnoreCase(name)) {
                folders.remove(i);
                removed = true;
            }
        }
        if (!removed) return false;

        String defaultFolder = defaultFolder(prefs);
        if (defaultFolder.equalsIgnoreCase(name)) defaultFolder = SAFE_DEFAULT;
        String selectedFolder = selectedFolder(prefs);
        if (selectedFolder.equalsIgnoreCase(name)) selectedFolder = defaultFolder;

        saveFolders(prefs, folders);
        prefs.edit()
                .putString(PREF_DEFAULT_FOLDER, defaultFolder)
                .putString(GeoUtils.PREF_FOLDER, selectedFolder)
                .apply();
        return true;
    }

    static void reset(SharedPreferences prefs) {
        prefs.edit()
                .putString(PREF_DEFAULT_FOLDER, SAFE_DEFAULT)
                .putString(GeoUtils.PREF_FOLDER, SAFE_DEFAULT)
                .apply();
        getFolders(prefs);
    }

    static String sanitize(String rawName) {
        if (rawName == null) return "";
        String name = rawName.trim().replaceAll("[\\\\/:*?\"<>|]", "_");
        name = name.replaceAll("\\s+", " ");
        name = name.replaceAll("^[. ]+|[. ]+$", "");
        return name;
    }

    private static String normalizeCategory(String rawName) {
        String name = sanitize(rawName);
        return LEGACY_DEFAULT.equalsIgnoreCase(name) ? SAFE_DEFAULT : name;
    }

    private static void saveFolders(SharedPreferences prefs, List<String> folders) {
        JSONArray array = new JSONArray();
        for (String folder : folders) {
            String name = normalizeCategory(folder);
            if (!name.isEmpty()) array.put(name);
        }
        prefs.edit().putString(PREF_FOLDER_LIST, array.toString()).apply();
    }

    private static void addUnique(List<String> folders, String folder) {
        if (folder != null && !folder.isEmpty() && !containsIgnoreCase(folders, folder)) folders.add(folder);
    }

    private static boolean containsIgnoreCase(List<String> folders, String folder) {
        String target = folder.toLowerCase(Locale.US);
        for (String item : folders) {
            if (item.toLowerCase(Locale.US).equals(target)) return true;
        }
        return false;
    }
}
