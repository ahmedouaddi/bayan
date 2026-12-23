package com.ahmed.bayan;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.ComponentName;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.InstallSourceInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.pm.ServiceInfo;
import android.content.res.XmlResourceParser;
import android.os.Build;
import android.provider.Settings;
import android.view.accessibility.AccessibilityManager;

import org.xmlpull.v1.XmlPullParser;

import java.util.List;

/**
 * Writes down what the phone thinks of Bayan, so a phone that hides the
 * accessibility service can be diagnosed without guessing. Nothing private:
 * only this app, its service and the accessibility switches.
 */
public final class Diagnostics {

    public static final String FILE_NAME = "bayan-diagnostic.txt";

    private Diagnostics() {}

    public static String build(Context context) {
        StringBuilder sb = new StringBuilder();
        sb.append("Bayan diagnostic\n");
        sb.append("================\n\n");

        packageFacts(context, sb);
        serviceLists(context, sb);
        bound(context, sb);
        secureSettings(context, sb);
        resolve(context, sb);
        configXml(context, sb);
        device(sb);
        touch(context, sb);
        events(context, sb);

        return sb.toString();
    }

    private static void line(StringBuilder sb, String label, String value) {
        sb.append(label).append(": ").append(value == null ? "" : value).append('\n');
    }

    private static void packageFacts(Context context, StringBuilder sb) {
        sb.append("[1] The app\n");
        String pkg = context.getPackageName();
        line(sb, "package", pkg);
        try {
            PackageInfo info = context.getPackageManager().getPackageInfo(pkg, 0);
            line(sb, "versionName", info.versionName);
            line(sb, "versionCode", String.valueOf(info.versionCode));
        } catch (Throwable t) {
            line(sb, "versionName", "unreadable: " + t.getClass().getSimpleName());
        }
        line(sb, "installer", installer(context, pkg));
        line(sb, "suspended", String.valueOf(suspended(context, pkg)));
        line(sb, "hidden", String.valueOf(hidden(context, pkg)));
        sb.append('\n');
    }

    private static String installer(Context context, String pkg) {
        try {
            if (Build.VERSION.SDK_INT >= 30) {
                InstallSourceInfo source = context.getPackageManager().getInstallSourceInfo(pkg);
                if (source == null) return "unknown";
                String by = source.getInstallingPackageName();
                String from = source.getInitiatingPackageName();
                return "installing=" + by + ", initiating=" + from;
            }
            return String.valueOf(context.getPackageManager().getInstallerPackageName(pkg));
        } catch (Throwable t) {
            return "unknown: " + t.getClass().getSimpleName();
        }
    }

    private static boolean suspended(Context context, String pkg) {
        try {
            if (Build.VERSION.SDK_INT >= 24) {
                return context.getPackageManager().isPackageSuspended(pkg);
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private static boolean hidden(Context context, String pkg) {
        try {
            ApplicationInfo info = context.getPackageManager().getApplicationInfo(pkg, 0);
            if (Build.VERSION.SDK_INT >= 29) {
                // ApplicationInfo.PRIVATE_FLAG_HIDDEN, read by reflection because
                // the field is not in the public SDK.
                java.lang.reflect.Field field = ApplicationInfo.class.getField("privateFlags");
                int flags = field.getInt(info);
                return (flags & 0x00000002) != 0;
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private static void serviceLists(Context context, StringBuilder sb) {
        sb.append("[2] Installed accessibility services\n");
        AccessibilityManager am = null;
        try {
            am = (AccessibilityManager) context.getSystemService(Context.ACCESSIBILITY_SERVICE);
        } catch (Throwable ignored) {}
        if (am == null) {
            line(sb, "getInstalledAccessibilityServiceList", "AccessibilityManager unavailable");
            sb.append('\n');
            return;
        }
        try {
            List<AccessibilityServiceInfo> installed = am.getInstalledAccessibilityServiceList();
            if (installed == null || installed.isEmpty()) {
                line(sb, "getInstalledAccessibilityServiceList", "(empty)");
            } else {
                for (AccessibilityServiceInfo info : installed) {
                    line(sb, "installed", component(info));
                }
            }
        } catch (Throwable t) {
            line(sb, "getInstalledAccessibilityServiceList", "failed: " + t.getClass().getSimpleName());
        }
        line(sb, "BayanService installed", String.valueOf(listed(am)));
        // What the system itself builds from the declaration, which is what Settings shows.
        try {
            List<AccessibilityServiceInfo> installed = am.getInstalledAccessibilityServiceList();
            if (installed != null) {
                for (AccessibilityServiceInfo info : installed) {
                    String name = component(info);
                    if (name == null || !name.contains("BayanService")) continue;
                    line(sb, "BayanService info id", String.valueOf(info.getId()));
                    line(sb, "BayanService info null", "false");
                    line(sb, "BayanService info eventTypes", "0x" + Integer.toHexString(info.eventTypes));
                    line(sb, "BayanService info feedbackType", "0x" + Integer.toHexString(info.feedbackType));
                    line(sb, "BayanService info flags", "0x" + Integer.toHexString(info.flags));
                    line(sb, "BayanService info notificationTimeout", String.valueOf(info.notificationTimeout));
                }
            }
        } catch (Throwable t) {
            line(sb, "BayanService info", "failed: " + t.getClass().getSimpleName());
        }

        sb.append("\n[3] Enabled accessibility services\n");
        try {
            List<AccessibilityServiceInfo> enabled =
                    am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK);
            if (enabled == null || enabled.isEmpty()) {
                line(sb, "getEnabledAccessibilityServiceList", "(empty)");
            } else {
                for (AccessibilityServiceInfo info : enabled) {
                    line(sb, "enabled", component(info));
                }
            }
        } catch (Throwable t) {
            line(sb, "getEnabledAccessibilityServiceList", "failed: " + t.getClass().getSimpleName());
        }
        sb.append('\n');
    }

    private static boolean listed(AccessibilityManager am) {
        try {
            List<AccessibilityServiceInfo> installed = am.getInstalledAccessibilityServiceList();
            if (installed == null) return false;
            for (AccessibilityServiceInfo info : installed) {
                String name = component(info);
                if (name != null && name.contains("BayanService")) return true;
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private static String component(AccessibilityServiceInfo info) {
        try {
            if (info == null || info.getResolveInfo() == null) return "(unreadable)";
            ServiceInfo si = info.getResolveInfo().serviceInfo;
            if (si == null) return "(unreadable)";
            return si.packageName + "/" + si.name;
        } catch (Throwable t) {
            return "(unreadable)";
        }
    }

    private static void bound(Context context, StringBuilder sb) {
        sb.append("[4] Running now\n");
        line(sb, "BayanService bound", String.valueOf(BayanService.connected));
        sb.append('\n');
    }

    private static void secureSettings(Context context, StringBuilder sb) {
        sb.append("[5] The accessibility switches in Settings.Secure\n");
        line(sb, "accessibility_enabled", secure(context, "accessibility_enabled"));
        line(sb, "enabled_accessibility_services", secure(context, "enabled_accessibility_services"));
        sb.append('\n');
    }

    private static String secure(Context context, String key) {
        try {
            String value = Settings.Secure.getString(context.getContentResolver(), key);
            return value == null ? "(not set)" : value;
        } catch (Throwable t) {
            return "(unreadable: " + t.getClass().getSimpleName() + ")";
        }
    }

    private static void resolve(Context context, StringBuilder sb) {
        sb.append("[6] Does the service component resolve?\n");
        ComponentName component = new ComponentName(context, BayanService.class);
        line(sb, "component", component.flattenToShortString());
        try {
            PackageManager pm = context.getPackageManager();
            ResolveInfo info = pm.resolveService(
                    new android.content.Intent("android.accessibilityservice.AccessibilityService")
                            .setComponent(component), PackageManager.GET_META_DATA);
            if (info == null || info.serviceInfo == null) {
                line(sb, "resolveService", "did not resolve");
            } else {
                ServiceInfo si = info.serviceInfo;
                line(sb, "resolveService", "resolved");
                line(sb, "service enabled", String.valueOf(si.enabled));
                line(sb, "service exported", String.valueOf(si.exported));
                line(sb, "service permission", String.valueOf(si.permission));
                int res = 0;
                if (si.metaData != null) {
                    res = si.metaData.getInt("android.accessibilityservice", 0);
                }
                line(sb, "meta-data android.accessibilityservice", String.valueOf(res));
                if (res != 0) {
                    try {
                        XmlResourceParser parser = context.getResources().getXml(res);
                        line(sb, "meta-data opens", parser == null ? "no" : "yes");
                        if (parser != null) parser.close();
                    } catch (Throwable t) {
                        line(sb, "meta-data opens", "failed: " + t.getClass().getSimpleName());
                    }
                }
            }
        } catch (Throwable t) {
            line(sb, "resolveService", "failed: " + t.getClass().getSimpleName());
        }
        sb.append('\n');
    }

    private static void configXml(Context context, StringBuilder sb) {
        sb.append("[7] The service config the phone will read\n");
        try {
            PackageManager pm = context.getPackageManager();
            ServiceInfo si = pm.getServiceInfo(
                    new ComponentName(context, BayanService.class), PackageManager.GET_META_DATA);
            if (si == null || si.metaData == null) {
                line(sb, "config", "no meta-data");
                sb.append('\n');
                return;
            }
            int res = si.metaData.getInt("android.accessibilityservice", 0);
            if (res == 0) {
                line(sb, "config", "meta-data has no resource");
                sb.append('\n');
                return;
            }
            XmlResourceParser parser = context.getResources().getXml(res);
            try {
                int event = parser.getEventType();
                while (event != XmlPullParser.END_DOCUMENT) {
                    if (event == XmlPullParser.START_TAG) {
                        line(sb, "element", parser.getName());
                        for (int i = 0; i < parser.getAttributeCount(); i++) {
                            line(sb, "  " + parser.getAttributeName(i),
                                    String.valueOf(parser.getAttributeValue(i)));
                        }
                    }
                    event = parser.next();
                }
            } finally {
                try { parser.close(); } catch (Throwable ignored) {}
            }
        } catch (Throwable t) {
            line(sb, "config", "failed: " + t.getClass().getSimpleName());
        }
        sb.append('\n');
    }

    private static void touch(Context context, StringBuilder sb) {
        sb.append("\n[10] Touch\n");
        sb.append("Android SDK: ").append(android.os.Build.VERSION.SDK_INT).append('\n');
        boolean exploring = false;
        try {
            android.view.accessibility.AccessibilityManager manager =
                    (android.view.accessibility.AccessibilityManager)
                            context.getSystemService(Context.ACCESSIBILITY_SERVICE);
            exploring = manager != null && manager.isTouchExplorationEnabled();
        } catch (Throwable ignored) {}
        sb.append("Explore by touch, as the phone reports it now: ")
                .append(exploring ? "on" : "off").append('\n');
        sb.append("Who owns touch: ").append(BayanService.touchReport()).append('\n');
        sb.append("Times Bayan had to ask for touch exploration again: ")
                .append(TouchGuard.reassertCount()).append('\n');
        sb.append("Touch lock: ").append(TouchGuard.isLocked() ? "on" : "off").append('\n');
        try {
            int shortcut = android.provider.Settings.Secure.getInt(context.getContentResolver(),
                    "accessibility_shortcut_enabled", -1);
            String target = android.provider.Settings.Secure.getString(context.getContentResolver(),
                    "accessibility_shortcut_target_service");
            sb.append("System accessibility shortcut enabled: ").append(shortcut).append('\n');
            sb.append("System accessibility shortcut target: ")
                    .append(target == null || target.length() == 0 ? "none" : target).append('\n');
        } catch (Throwable t) {
            sb.append("System accessibility shortcut: unreadable\n");
        }
    }

    private static void events(Context context, StringBuilder sb) {
        sb.append("\n[9] What happened, newest last\n");
        sb.append(EventLog.dump(context)).append('\n');
    }

    private static void device(StringBuilder sb) {
        sb.append("[8] The phone\n");
        line(sb, "manufacturer", Build.MANUFACTURER);
        line(sb, "model", Build.MODEL);
        line(sb, "android", Build.VERSION.RELEASE);
        line(sb, "sdk", String.valueOf(Build.VERSION.SDK_INT));
    }
}
