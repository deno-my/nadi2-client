use super::*;

const KEY: &str = "ghp_abcdefghijklmnopqrstuvwxyz0123456789AB";

fn names(all: &[&str]) -> Vec<String> {
    all.iter().map(|name| name.to_string()).collect()
}

fn one(value: &str) -> Described {
    let element = Element {
        value: value.into(),
        ..Element::new("AXStaticText", None)
    };
    Described {
        elements: vec![element],
        page: None,
    }
}

fn refused(described: Described) -> Code {
    allowed(described).unwrap_err().code
}

#[test]
fn password_managers_and_prompts_are_private() {
    for app in [
        &["com.1password.1password", "1Password"][..],
        &["com.bitwarden.desktop"],
        &["org.keepassxc.keepassxc"],
        // Its bundle id alone does not say it.
        &["me.proton.pass.electron", "Proton Pass"],
        &["com.apple.Passwords"],
        &["com.apple.keychainaccess"],
        &["com.apple.SecurityAgent"],
        &["com.apple.LocalAuthentication.UIAgent"],
        // A helper inside the app, under a name of its own.
        &["com.example.renderer", "Renderer", "Dashlane"],
        // Nothing is known of it.
        &[],
        &[" "],
    ] {
        assert!(is_private_app(&names(app)), "{app:?}");
    }
    for app in [
        &["com.apple.Safari", "Safari"],
        &["com.apple.Notes", "Notes"],
    ] {
        assert!(!is_private_app(&names(app)), "{app:?}");
    }
}

#[test]
fn private_browser_windows_are_known_in_many_languages() {
    for title in [
        "Bank — Mozilla Firefox Private Browsing",
        "New Tab - Google Chrome (Incognito)",
        "Bank - [InPrivate] - Microsoft Edge",
        "Bank — Mozilla Firefox Privater Modus",
        "Banque — Navigation privée de Mozilla Firefox",
        "銀行 — Mozilla Firefox プライベートブラウジング",
        "Банк — Приватный просмотр Mozilla Firefox",
        "Bank - Google Chrome (Samaran)",
        "銀行 - Google Chrome（シークレット モード）",
    ] {
        assert!(is_private_title(title), "{title}");
    }
    for title in [
        "",
        "Bank — Mozilla Firefox",
        "Anonym surfen: so geht es - Google Chrome",
        "Samaran (band) - Wikipedia - Google Chrome",
        "incognitos",
    ] {
        assert!(!is_private_title(title), "{title}");
    }
}

/// As Safari puts it together: the title of the page, a comma, and these words.
#[test]
fn private_safari_windows_are_known_in_all_its_languages() {
    for title in [
        "Bank, Private Browsing",
        "Bank, Pelayaran Peribadi",
        "Bank, „Privates Surfen“",
        "Banque, navigation privée",
        "Banco con navegación privada",
        "Banca, navigazione privata",
        "銀行、プライベートブラウズ",
        "银行，无痕浏览",
        "銀行，「私密瀏覽」",
        "은행, 개인정보 보호 브라우징",
        "Банк, частный доступ",
        "Банк, приватний перегляд",
        "Banka, Özel Dolaşma",
        "\u{200f}بنك، التصفح الخاص",
        "\u{200f}בנק, בגלישה פרטית",
        "ท่องเว็บแบบส่วนตัวเรื่องธนาคาร",
        "बैंक, गोपनीय ब्राउज़िंग",
    ] {
        assert!(is_private_title(title), "{title}");
    }
}

#[test]
fn browsers_are_known_by_a_part_of_their_name() {
    for app in [
        "com.apple.Safari",
        "com.google.Chrome.canary",
        "org.mozilla.firefox",
        "com.microsoft.edgemac",
        "com.brave.Browser",
        "company.thebrowser.Browser",
        "com.operasoftware.Opera",
        "Tor Browser",
    ] {
        assert!(is_browser(&names(&[app])), "{app}");
    }
    for app in ["com.apple.Notes", "com.apple.TextEdit", "com.apple.mail"] {
        assert!(!is_browser(&names(&[app])), "{app}");
    }
}

#[test]
fn a_password_field_is_known_by_its_role_or_its_subrole() {
    assert!(is_secure("AXTextField", "AXSecureTextField"));
    assert!(is_secure("AXSecureTextField", ""));
    assert!(!is_secure("AXTextField", "AXSearchField"));
}

#[test]
fn keys_are_known_by_their_shape() {
    for text in [
        KEY,
        "token=github_pat_11ABCDEFG0abcdefghijkl",
        "sk-ant-api03-Zk3v9QmX7pLr2TnB5wYd8c",
        "xoxb-1234567890-abc",
        "AKIAIOSFODNN7EXAMPLE",
        "AIzaSyA1234567890abcdefghijklmnopqrstuv",
        "glpat-abcdefghij0123456789",
        "rk_live_abcdefghij0123456789",
        "-----BEGIN OPENSSH PRIVATE KEY-----\nb3Bl",
        "Authorization: Bearer abcdefghijklmnop0123456789",
        "\"api_key\": \"abcdefghijklmnop0123456789\"",
        "X-API-Key:\n  abcdefghijklmnop0123456789",
    ] {
        assert!(looks_like_a_key(text), "{text}");
    }
    for text in [
        "1,240",
        "sk-your-key-goes-here-please",
        "task-abcdefghijklmnop0123456789",
        "ghp_short",
        "ASIAPACIFICHEADQUARTERSOFFICE",
        "-----BEGIN PUBLIC KEY-----",
        "the bearer of this letter",
        "api-key: see https://example.com/docs/keys/2026/overview",
    ] {
        assert!(!looks_like_a_key(text), "{text}");
    }
}

#[test]
fn a_key_in_any_of_the_texts_refuses_all_of_them() {
    let mut parents = one("harmless");
    parents.elements.push(Element {
        name: format!("Token {KEY}"),
        ..Element::new("AXRow", None)
    });
    assert_eq!(refused(parents), Code::Secret);

    let mut help = one("harmless");
    help.elements[0].description = KEY.into();
    assert_eq!(refused(help), Code::Secret);

    for page in [
        Page {
            title: KEY.into(),
            url: String::new(),
        },
        // Also in the part of the address that is left out.
        Page {
            title: String::new(),
            url: format!("https://example.com/?token={KEY}"),
        },
    ] {
        let mut on_page = one("harmless");
        on_page.page = Some(page);
        assert_eq!(refused(on_page), Code::Secret);
    }
}

#[test]
fn a_key_at_the_cut_is_not_given_in_part() {
    let begins_before = format!("{} {KEY}", "a".repeat(MAX_TEXT - 20));
    assert_eq!(refused(one(&begins_before)), Code::Secret);
}

#[test]
fn a_long_text_is_cut_as_the_server_counts() {
    let cut = |value: &str| allowed(one(value)).unwrap().elements[0].value.clone();
    assert_eq!(cut(&"é".repeat(5_000)).chars().count(), 4_000);
    // Each of these counts as two, and none is cut in half.
    assert_eq!(cut(&"😀".repeat(3_000)).chars().count(), 2_000);
    assert_eq!(
        cut(&format!("a{}", "😀".repeat(3_000))).chars().count(),
        2_000
    );
    assert_eq!(title(&"a".repeat(300)).unwrap().len(), 200);
}

#[test]
fn an_address_loses_its_query_and_what_is_not_a_web_page() {
    let page = "https://example.com/orders/7";
    for more in ["", "?token=1", "#part", "?a=1#b"] {
        assert_eq!(address(&format!("{page}{more}")).as_deref(), Some(page));
    }
    for url in [
        "",
        "https://",
        "http://example.com/",
        "file:///Users/me/plan.html",
        "https://me:secret@example.com/",
    ] {
        assert_eq!(address(url), None, "{url}");
    }
    assert_eq!(address(&format!("{page}/{}", "a".repeat(2_048))), None);
}
