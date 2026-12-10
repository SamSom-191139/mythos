// @id anime3rb
// @name Anime3rb
// @version 1.0.0
// @category ANIME

async function getStreams(media) {
  var base = "https://anime3rb.com";
  var searchUrl = base + "/search?q=" + encodeURIComponent(media.title);
  var res = await fetch(searchUrl, {
    headers: { "Referer": base + "/" }
  });
  if (!res.ok) return [];
  var searchHtml = await res.text();

  var titleMatch = searchHtml.match(/href=["'](https?:\/\/anime3rb\.com\/titles\/[^"']+)["']/i);
  if (!titleMatch) return [];
  var titleUrl = titleMatch[1];

  var titleRes = await fetch(titleUrl, { headers: { "Referer": base + "/" } });
  if (!titleRes.ok) return [];
  var titleHtml = await titleRes.text();

  var targetUrl = titleUrl;
  if (media.type === "TV" && media.episode) {
    var epRegex = new RegExp("href=[\"'](https?:\\/\\/anime3rb\\.com\\/episode\\/[^\"']*\\/" + media.episode + "(?:[^0-9\"']|$)[^\"']*)[\"']", "i");
    var epMatch = titleHtml.match(epRegex);
    if (epMatch) targetUrl = epMatch[1];
  } else {
    var firstEp = titleHtml.match(/href=["'](https?:\/\/anime3rb\.com\/episode\/[^"']+)["']/i);
    if (firstEp) targetUrl = firstEp[1];
  }

  var epRes = await fetch(targetUrl, { headers: { "Referer": titleUrl } });
  if (!epRes.ok) return [];
  var pageHtml = await epRes.text();

  var found = extractFromHtml(pageHtml, targetUrl, "Anime3rb");
  if (found.length > 0) return found;
  return [{ url: targetUrl, label: "Anime3rb", referer: titleUrl, isDirectStream: false }];
}
