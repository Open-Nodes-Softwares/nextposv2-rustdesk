//! NextPOS remote support: settings built into this program.
//!
//! The ID server and its public key come from the build's environment
//! (NEXTPOS_ID_SERVER, NEXTPOS_SERVER_KEY, optionally NEXTPOS_RELAY_SERVER),
//! so they are not in the source. When set, they override anything stored on
//! the device or given on the command line, so the program only ever talks to
//! our servers.

use hbb_common::config;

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

/// Puts the built-in settings above everything else. Safe to call more than once.
pub fn apply_build_settings() {
    let settings = build_settings();
    if settings.is_empty() {
        return;
    }
    let mut over = config::OVERWRITE_SETTINGS.write().unwrap();
    for (k, v) in settings {
        over.insert(k.to_owned(), v.to_owned());
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn id_and_key_go_together() {
        let s = build_settings();
        let has_id = s.iter().any(|(k, _)| *k == "custom-rendezvous-server");
        let has_key = s.iter().any(|(k, _)| *k == "key");
        assert_eq!(has_id, has_key);
    }

    #[test]
    fn applied_settings_win() {
        apply_build_settings();
        for (k, v) in build_settings() {
            assert_eq!(config::Config::get_option(k), v);
        }
    }
}
