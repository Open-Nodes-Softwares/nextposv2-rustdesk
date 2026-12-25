//! NextPOS remote support: settings built into this program.
//!
//! The ID server and its public key come from the build's environment
//! (NEXTPOS_ID_SERVER, NEXTPOS_SERVER_KEY, optionally NEXTPOS_RELAY_SERVER),
//! so they are not in the source. When set, they override anything stored on
//! the device or given on the command line, so the program only ever talks to
//! our servers.
//!
//! It also locks the program down to what a NextPOS station needs: it only
//! takes support sessions, never connects out, and has file transfer, the
//! clipboard, the update check, accounts and the settings screen switched off.
//! These can't be changed on the device. NextPOS still sets the access secret
//! from the command line.

use hbb_common::config;
use std::collections::HashMap;

const ID_SERVER: Option<&str> = option_env!("NEXTPOS_ID_SERVER");
const SERVER_KEY: Option<&str> = option_env!("NEXTPOS_SERVER_KEY");
const RELAY_SERVER: Option<&str> = option_env!("NEXTPOS_RELAY_SERVER");

fn non_empty(v: Option<&'static str>) -> Option<&'static str> {
    v.map(str::trim).filter(|s| !s.is_empty())
}

/// The built-in settings, as (option, value) pairs. Empty when the build had none.
pub fn build_settings() -> Vec<(&'static str, &'static str)> {
    let mut out = Vec::new();
    if let (Some(id), Some(key)) = (non_empty(ID_SERVER), non_empty(SERVER_KEY)) {
        out.push(("custom-rendezvous-server", id));
        out.push(("key", key));
        if let Some(relay) = non_empty(RELAY_SERVER) {
            out.push(("relay-server", relay));
        }
    }
    out
}

/// Features a station doesn't need, switched off for good (`Config` options).
pub const LOCKED_OPTIONS: &[(&str, &str)] = &[
    ("enable-file-transfer", "N"),
    ("enable-clipboard", "N"),
    ("enable-file-copy-paste", "N"),
    ("enable-audio", "N"),
    ("enable-camera", "N"),
    ("enable-terminal", "N"),
    ("enable-tunnel", "N"),
    ("enable-remote-printer", "N"),
    ("enable-remote-restart", "N"),
    ("enable-lan-discovery", "N"),
    ("direct-server", "N"),
    ("allow-remote-config-modification", "N"),
];

/// Windows stations: sessions open only with the access secret NextPOS sets, and
/// nobody at the till is asked to accept (the same as the station kit). Not on
/// Android yet: nothing sets the secret there until NextPOS has a way to.
#[cfg(windows)]
pub const SECRET_ONLY_OPTIONS: &[(&str, &str)] = &[
    ("verification-method", "use-permanent-password"),
    ("approve-mode", "password"),
];

/// This device's own settings (`LocalConfig` options): no update check or self-update,
/// no warning about phone scams (sessions come only through the portal), and no IPv6 or
/// WebRTC direct connections, so nothing asks outside STUN servers for our address.
pub const LOCKED_LOCAL_OPTIONS: &[(&str, &str)] = &[
    ("enable-check-update", "N"),
    ("allow-auto-update", "N"),
    ("show-scam-warning", "N"),
    ("enable-ipv6-punch", "N"),
    ("enable-webrtc", "N"),
];

/// Fixed for the program's life: incoming sessions only, no settings screen,
/// no address book or account sign-in, nothing listening for direct connections.
pub const HARD_OPTIONS: &[(&str, &str)] = &[
    ("conn-type", "incoming"),
    ("disable-settings", "Y"),
    ("disable-ab", "Y"),
    ("disable-account", "Y"),
    ("disable-tcp-listen", "Y"),
];

/// With the settings screen off, NextPOS still sets the access secret from the command line.
/// No calls to a RustDesk Pro account server (port 21114): we run the free servers only.
pub const BUILTIN_OPTIONS: &[(&str, &str)] = &[
    ("allow-command-line-settings-when-settings-disabled", "Y"),
    ("register-device", "N"),
    // Staff can't stop support on the tablet; the store switches it off through NextPOS.
    ("hide-stop-service", "Y"),
    // No tray icon on Windows: nothing on a till to click, open or quit.
    ("hide-tray", "Y"),
];

/// Windows stations have no RustDesk window: started with no arguments (a shortcut, a
/// double-click) or asked to connect out, the program just exits. The connection window
/// (`--cm`) still opens during a session, as it carries the "Support is connected" banner,
/// and the command-line switches NextPOS uses (`--silent-install`, `--password`,
/// `--get-id`) work as before.
pub fn station_opens_no_window(args: &[String], connects_out: bool) -> bool {
    is_station() && (args.is_empty() || connects_out)
}

/// True on a NextPOS station build (the settings screen is locked off for good).
pub fn is_station() -> bool {
    hbb_common::config::is_disable_settings()
}

/// Per-session permissions sent by the ID server (RustDesk Pro's "control permissions")
/// can switch features like file transfer back on. A station ignores them, so only its
/// own locked settings count, whatever a server sends.
pub fn station_permissions<T>(from_server: Option<T>) -> Option<T> {
    permissions_for(is_station(), from_server)
}

fn permissions_for<T>(station: bool, from_server: Option<T>) -> Option<T> {
    if station {
        None
    } else {
        from_server
    }
}

/// Puts the built-in settings above everything else. Safe to call more than once.
pub fn apply_build_settings() {
    let settings = build_settings();
    let mut over = config::OVERWRITE_SETTINGS.write().unwrap();
    apply_to(&mut over, &settings);
    apply_to(&mut over, LOCKED_OPTIONS);
    #[cfg(windows)]
    apply_to(&mut over, SECRET_ONLY_OPTIONS);
    drop(over);
    apply_to(&mut config::OVERWRITE_LOCAL_SETTINGS.write().unwrap(), LOCKED_LOCAL_OPTIONS);
    apply_to(&mut config::HARD_SETTINGS.write().unwrap(), HARD_OPTIONS);
    apply_to(&mut config::BUILTIN_SETTINGS.write().unwrap(), BUILTIN_OPTIONS);
}

fn apply_to(over: &mut HashMap<String, String>, settings: &[(&str, &str)]) {
    for (k, v) in settings {
        over.insert((*k).to_owned(), (*v).to_owned());
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    // These tests never touch the program's shared settings, so other tests
    // in the same run see the device's settings unchanged.

    #[test]
    fn stations_ignore_permissions_from_the_server() {
        assert_eq!(permissions_for(true, Some("file transfer on")), None);
        assert_eq!(permissions_for(false, Some("file transfer on")), Some("file transfer on"));
        assert_eq!(permissions_for::<&str>(false, None), None);
    }

    #[test]
    fn id_and_key_go_together() {
        let s = build_settings();
        let has_id = s.iter().any(|(k, _)| *k == "custom-rendezvous-server");
        let has_key = s.iter().any(|(k, _)| *k == "key");
        assert_eq!(has_id, has_key);
    }

    #[test]
    fn built_in_settings_replace_stored_ones() {
        let mut over = HashMap::new();
        over.insert("custom-rendezvous-server".to_owned(), "elsewhere.example".to_owned());
        over.insert("other-option".to_owned(), "kept".to_owned());
        let ours = [("custom-rendezvous-server", "ours.example:21116"), ("key", "abc=")];
        apply_to(&mut over, &ours);
        assert_eq!(over["custom-rendezvous-server"], "ours.example:21116");
        assert_eq!(over["key"], "abc=");
        assert_eq!(over["other-option"], "kept");
    }

    /// Contract section 8: file transfer, the clipboard and direct access are off on a station.
    /// Named here, not read from LOCKED_OPTIONS, so a line deleted there fails this test
    /// (NXTPOSV2RS-76, from Research's list on NXTPOSV2-540).
    const CONTRACT_OFF: &[&str] = &[
        "enable-file-transfer",
        "enable-file-copy-paste",
        "enable-clipboard",
        "direct-server",
        "enable-tunnel",
        "enable-terminal",
        "enable-remote-restart",
        "enable-lan-discovery",
        "allow-remote-config-modification",
    ];

    #[test]
    fn the_contracts_switched_off_features_are_locked_and_in_force() {
        for k in CONTRACT_OFF {
            assert!(LOCKED_OPTIONS.contains(&(*k, "N")), "{k} is not locked off");
        }
        // Applied the way apply_build_settings applies them, to a map of this test's own: changing
        // RustDesk's shared settings here would switch features off under other tests running alongside.
        let mut over = HashMap::new();
        over.insert("enable-file-transfer".to_owned(), "Y".to_owned()); // a setting someone turned on
        apply_to(&mut over, LOCKED_OPTIONS);
        for k in CONTRACT_OFF {
            let v = over.get(*k).map(String::as_str);
            assert_eq!(v, Some("N"), "{k} is not in force");
            assert!(!config::option2bool(k, v.unwrap()), "{k} still reads as on");
        }
        // Nothing listens for direct connections either.
        assert!(HARD_OPTIONS.contains(&("disable-tcp-listen", "Y")));
    }

    #[test]
    fn station_features_are_switched_off() {
        for (k, v) in LOCKED_OPTIONS {
            assert!(k.starts_with("enable-") || k.starts_with("allow-") || *k == "direct-server");
            assert!(!config::option2bool(k, v), "{k} would still be on");
        }
        for (k, v) in LOCKED_LOCAL_OPTIONS {
            assert!(!config::option2bool(k, v), "{k} would still be on");
        }
        assert!(HARD_OPTIONS.contains(&("conn-type", "incoming")));
        #[cfg(windows)]
        assert!(SECRET_ONLY_OPTIONS.contains(&("verification-method", "use-permanent-password")));
        assert!(BUILTIN_OPTIONS
            .contains(&("allow-command-line-settings-when-settings-disabled", "Y")));
        assert!(BUILTIN_OPTIONS.contains(&("register-device", "N")));
        assert!(BUILTIN_OPTIONS.contains(&("hide-stop-service", "Y")));
        assert!(BUILTIN_OPTIONS.contains(&("hide-tray", "Y")));
        assert!(LOCKED_LOCAL_OPTIONS.contains(&("show-scam-warning", "N")));
        assert!(LOCKED_LOCAL_OPTIONS.contains(&("enable-ipv6-punch", "N")));
        assert!(LOCKED_LOCAL_OPTIONS.contains(&("enable-webrtc", "N")));
        assert!(LOCKED_OPTIONS.contains(&("enable-lan-discovery", "N")));
    }

    #[test]
    fn empty_values_are_ignored() {
        assert_eq!(non_empty(Some("  ")), None);
        assert_eq!(non_empty(None), None);
        assert_eq!(non_empty(Some(" a ")), Some("a"));
    }
}
