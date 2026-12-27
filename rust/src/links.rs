//! Takes the parts out of a link that only follow the person who opens it.

const EVERYWHERE: &[&str] = &[
    "fbclid", "gclid", "gclsrc", "dclid", "gbraid", "wbraid", "msclkid", "yclid", "ysclid", "ymclid", "twclid", "ttclid",
    "igshid", "igsh", "mc_cid", "mc_eid", "_hsenc", "_hsmi", "mkt_tok", "oly_anon_id", "oly_enc_id", "vero_id", "wickedid",
    "_openstat", "rb_clickid", "s_cid", "ml_subscriber", "ml_subscriber_hash", "__s", "_ga", "_gl", "epik", "srsltid",
];
const PREFIXES: &[&str] = &["utm_", "hsa_", "pk_", "mtm_", "matomo_", "ga_"];

/// Short names that mean something else on other sites.
const SITES: &[(&str, &[&str])] = &[
    ("youtube.com", &["si", "pp", "feature", "ab_channel"]),
    ("youtu.be", &["si", "feature"]),
    ("spotify.com", &["si", "context", "nd", "pt"]),
    ("x.com", &["s", "t", "ref_src", "ref_url"]),
    ("twitter.com", &["s", "t", "ref_src", "ref_url"]),
    ("tiktok.com", &["_t", "_r", "is_from_webapp", "sender_device", "share_app_id", "share_link_id", "u_code", "web_id"]),
    ("instagram.com", &["img_index_source", "ig_rid"]),
    ("reddit.com", &["share_id", "rdt", "ref", "ref_source"]),
    ("aliexpress.com", &["spm", "scm", "algo_pvid", "algo_exp_id", "pdp_npi", "gatewayAdapt", "sk", "aff_platform", "aff_trace_key"]),
    ("ozon.ru", &["asb", "asb2", "avtc", "avte", "avts", "sh"]),
    ("vk.com", &["from", "ref"]),
];

fn host(link: &str) -> &str {
    let rest = link.split_once("://").map_or(link, |(_, rest)| rest);
    let rest = &rest[..rest.find(['/', '?', '#']).unwrap_or(rest.len())];
    let rest = rest.rsplit_once('@').map_or(rest, |(_, host)| host);
    rest.split(':').next().unwrap_or(rest)
}

fn follows(host: &str, name: &str) -> bool {
    let name = name.to_ascii_lowercase();
    EVERYWHERE.contains(&name.as_str())
        || PREFIXES.iter().any(|prefix| name.starts_with(prefix))
        || SITES.iter().any(|(site, names)| {
            (host == *site || host.strip_suffix(site).is_some_and(|rest| rest.ends_with('.')))
                && names.iter().any(|known| known.eq_ignore_ascii_case(&name))
        })
}

pub fn clean(link: &str) -> String {
    let (body, fragment) = match link.split_once('#') {
        Some((body, fragment)) => (body, Some(fragment)),
        None => (link, None),
    };
    let Some((path, query)) = body.split_once('?') else {
        return link.to_owned();
    };
    let host = host(link).to_ascii_lowercase();
    let kept: Vec<&str> = query
        .split('&')
        .filter(|part| !part.is_empty() && !follows(&host, part.split('=').next().unwrap_or(part)))
        .collect();
    let mut result = path.to_owned();
    if !kept.is_empty() {
        result.push('?');
        result.push_str(&kept.join("&"));
    }
    if let Some(fragment) = fragment {
        result.push('#');
        result.push_str(fragment);
    }
    result
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn only_the_followers_go() {
        assert_eq!(clean("https://a.b/c?utm_source=x&id=5&fbclid=1#top"), "https://a.b/c?id=5#top");
        assert_eq!(clean("https://a.b/c?utm_source=x"), "https://a.b/c");
        assert_eq!(clean("https://youtu.be/abc?si=123&t=42"), "https://youtu.be/abc?t=42");
        assert_eq!(clean("https://www.youtube.com/watch?v=abc&si=1"), "https://www.youtube.com/watch?v=abc");
        assert_eq!(clean("https://notyoutube.com/?si=1"), "https://notyoutube.com/?si=1");
        assert_eq!(clean("https://x.com/a/status/1?s=20&t=zz"), "https://x.com/a/status/1");
        assert_eq!(clean("https://shop.com/?s=boots&t=2"), "https://shop.com/?s=boots&t=2");
        assert_eq!(clean("https://a.b/c"), "https://a.b/c");
        assert_eq!(clean("tg://resolve?domain=x"), "tg://resolve?domain=x");
        assert_eq!(clean(""), "");
        assert_eq!(clean("https://привет.рф/?q=мир&utm_id=1"), "https://привет.рф/?q=мир");
    }
}
