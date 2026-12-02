use adblock::Engine;
use adblock::lists::{FilterSet, ParseOptions};
use adblock::request::Request;
use adblock::resources::{MimeType, PermissionMask, Resource, ResourceType};
use base64::{Engine as _, engine::general_purpose::STANDARD};
use jni::JNIEnv;
use jni::objects::{JClass, JString};
use jni::sys::{JNI_FALSE, JNI_TRUE, jboolean, jstring};
use std::ptr;
use std::sync::RwLock;

struct FilterEngines {
    page: Engine,
    popup: Engine,
}

static ENGINES: RwLock<Option<FilterEngines>> = RwLock::new(None);
const BUNDLED_SCRIPTLETS: PermissionMask = PermissionMask::from_bits(1);
const SCRIPTLETS: &[(&str, &[&str], &str)] = &[
    (
        "escroll-youtube-skip.js",
        &[],
        include_str!("youtube-skip.js"),
    ),
];

// adblock-rust has no popup request type. Compile the popup-only rules as
// document rules in a separate engine used exclusively for new windows.
fn popup_engine(lists: &str) -> Engine {
    let mut popup_rules = String::new();
    for rule in lists.lines() {
        let rule = rule.trim();
        if rule.starts_with(['!', '[']) || rule.contains('#') {
            continue;
        }
        let Some((pattern, options)) = rule.rsplit_once('$') else { continue };
        if !options.split(',').any(|option| matches!(option, "popup" | "popunder")) {
            continue;
        }
        popup_rules.push_str(pattern);
        popup_rules.push('$');
        let mut first = true;
        for option in options.split(',').filter(|option| !matches!(*option, "popup" | "popunder")) {
            if !first {
                popup_rules.push(',');
            }
            popup_rules.push_str(option);
            first = false;
        }
        if !first {
            popup_rules.push(',');
        }
        popup_rules.push_str("document\n");
    }
    let mut filters = FilterSet::new(false);
    filters.add_filter_list(popup_rules, ParseOptions::default());
    Engine::new_with_filter_set(filters)
}

fn make_engine(lists: String) -> Engine {
    let mut filters = FilterSet::new(false);
    filters.add_filter_list(lists, ParseOptions::default());
    filters.add_filter_list(
        concat!(
            "##.ad-interstitial\n",
            "###ad-interstitial\n",
            "##[data-ad-format=\"interstitial\"]\n",
            "##[data-ad-overlay=\"true\"]\n",
            "youtube.com##.ytp-ad-overlay-container\n",
            "youtube.com##ytd-promoted-sparkles-web-renderer\n",
            "youtube.com##ytd-ad-slot-renderer\n",
            "youtube.com##ytm-promoted-sparkles-web-renderer\n",
            "youtube.com##ytm-ad-slot-renderer\n",
            "youtube.com##+js(escroll-youtube-skip)\n",
        ).into(),
        ParseOptions {
            permissions: BUNDLED_SCRIPTLETS,
            ..Default::default()
        },
    );
    let mut engine = Engine::new_with_filter_set(filters);
    engine.use_resources(SCRIPTLETS.iter().map(|(name, aliases, source)| Resource {
        name: name.to_string(),
        aliases: aliases.iter().map(|alias| alias.to_string()).collect(),
        kind: ResourceType::Mime(MimeType::ApplicationJavascript),
        content: STANDARD.encode(source),
        dependencies: Vec::new(),
        permission: BUNDLED_SCRIPTLETS,
    }));
    engine
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_app_escroll_browser_AdFilter_installRules(
    mut env: JNIEnv,
    _: JClass,
    rules: JString,
) -> jboolean {
    let Ok(rules) = env.get_string(&rules) else {
        return JNI_FALSE;
    };
    let lists: String = rules.into();
    let popup = popup_engine(&lists);
    let page = make_engine(lists);
    let Ok(mut active) = ENGINES.write() else {
        return JNI_FALSE;
    };
    *active = Some(FilterEngines { page, popup });
    JNI_TRUE
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_app_escroll_browser_AdFilter_matches(
    mut env: JNIEnv,
    _: JClass,
    url: JString,
    source: JString,
    kind: JString,
    method: JString,
) -> jboolean {
    let read = |env: &mut JNIEnv, value: &JString| -> Option<String> {
        env.get_string(value).ok().map(Into::into)
    };
    let (Some(url), Some(source), Some(kind), Some(method)) = (
        read(&mut env, &url),
        read(&mut env, &source),
        read(&mut env, &kind),
        read(&mut env, &method),
    ) else {
        return JNI_FALSE;
    };
    let popup = kind == "popup";
    let request_type = if popup { "document" } else { &kind };
    let Ok(request) = Request::new(&url, &source, request_type, &method) else {
        return JNI_FALSE;
    };
    let Ok(active) = ENGINES.read() else {
        return JNI_FALSE;
    };
    let Some(engines) = active.as_ref() else {
        return JNI_FALSE;
    };
    let engine = if popup { &engines.popup } else { &engines.page };
    if engine.check_network_request(&request).should_block() { JNI_TRUE } else { JNI_FALSE }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_app_escroll_browser_AdFilter_cosmetics(
    mut env: JNIEnv,
    _: JClass,
    url: JString,
    tokens: JString,
    initial: jboolean,
) -> jstring {
    let (Ok(url), Ok(tokens)) = (
        env.get_string(&url).map(String::from),
        env.get_string(&tokens).map(String::from),
    ) else {
        return ptr::null_mut();
    };
    let Ok(active) = ENGINES.read() else {
        return ptr::null_mut();
    };
    let Some(engines) = active.as_ref() else {
        return ptr::null_mut();
    };
    let engine = &engines.page;
    let resources = engine.url_cosmetic_resources(&url);
    let mut selectors = if initial == JNI_TRUE {
        resources.hide_selectors
    } else {
        Default::default()
    };
    if !resources.generichide {
        let (classes, ids): (Vec<String>, Vec<String>) =
            serde_json::from_str(&tokens).unwrap_or_default();
        selectors.extend(engine.hidden_class_id_selectors(classes, ids, &resources.exceptions));
    }
    let script = if initial == JNI_TRUE { &*resources.injected_script } else { "" };
    let result = serde_json::json!({"selectors": selectors, "script": script}).to_string();
    env.new_string(result).map(JString::into_raw).unwrap_or(ptr::null_mut())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn matches_third_party_rules_and_honors_exceptions() {
        let engine = make_engine(
            "||tracker.test^$third-party\n@@||tracker.test/allowed^\nexample.test##.banner\n##.generic\nexample.test##+js(escroll-youtube-skip)"
                .into(),
        );
        let blocked = |url, source| {
            engine
                .check_network_request(&Request::new(url, source, "script", "GET").unwrap())
                .should_block()
        };
        assert!(blocked("https://tracker.test/pixel", "https://example.test/"));
        assert!(!blocked("https://tracker.test/allowed", "https://example.test/"));
        assert!(!blocked("https://tracker.test/pixel", "https://tracker.test/"));
        let resources = engine.url_cosmetic_resources("https://example.test/");
        assert!(resources.hide_selectors.contains(".banner"));
        assert_eq!(
            engine.hidden_class_id_selectors(["generic"], [] as [&str; 0], &resources.exceptions),
            [".generic"]
        );
        assert!(engine.url_cosmetic_resources("https://m.youtube.com/watch").injected_script.contains("ad-showing"));
        assert!(engine.url_cosmetic_resources("https://example.test/").injected_script.is_empty());
    }

    #[test]
    fn applies_popup_only_rules_to_new_windows() {
        let engine = popup_engine(
            "||popup.test^$popup,third-party\n@@||popup.test/allowed^$popup\n||ordinary.test^",
        );
        let blocked = |url, source| {
            engine.check_network_request(
                &Request::new(url, source, "document", "GET").unwrap(),
            ).should_block()
        };
        assert!(blocked("https://popup.test/offer", "https://example.test/"));
        assert!(!blocked("https://popup.test/allowed", "https://example.test/"));
        assert!(!blocked("https://popup.test/offer", "https://popup.test/"));
        assert!(!blocked("https://ordinary.test/", "https://example.test/"));
    }

}
