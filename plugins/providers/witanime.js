// @id witanime
// @name WitAnime
// @version 1.0.0
// @category ANIME

async function getStreams(media) {
  var base = "https://witanime.site";
  var res = await fetch(base + "/?s=" + encodeURIComponent(media.title), {
    headers: { "Referer": base + "/" }
  });
  if (!res.ok) return [];
  var searchHtml = await res.text();

  var animeMatch = searchHtml.match(/href=["'](https?:\/\/witanime\.site\/anime\/[^"']+)["']/i);
  if (!animeMatch) return [];
  var animeUrl = animeMatch[1];

  var animeRes = await fetch(animeUrl, { headers: { "Referer": base + "/" } });
  if (!animeRes.ok) return [];
  var animeHtml = await animeRes.text();

  var targetUrl = animeUrl;
  if (media.type === "TV" && media.episode) {
    var epRegex = new RegExp(
      "href=[\"'](https?:\\/\\/witanime\\.site\\/episode\\/[^\"']*(?:episode-|%d8%a7%d9%84%d8%ad%d9%84%d9%82%d8%a9-|\\u0627\\u0644\\u062d\\u0644\\u0642\\u0629-)" +
        media.episode +
        "(?:[^0-9\"']|$)[^\"']*)[\"']",
      "i"
    );
    var epMatch = animeHtml.match(epRegex);
    if (epMatch) {
      targetUrl = epMatch[1];
    } else {
      var anyEp = animeHtml.match(/href=["'](https?:\/\/witanime\.site\/episode\/[^"']+)["']/i);
      if (anyEp) targetUrl = anyEp[1];
    }
  } else {
    var firstEp = animeHtml.match(/href=["'](https?:\/\/witanime\.site\/episode\/[^"']+)["']/i);
    if (firstEp) targetUrl = firstEp[1];
  }

  var epRes = await fetch(targetUrl, { headers: { "Referer": animeUrl } });
  if (!epRes.ok) return [];
  var pageHtml = await epRes.text();

  var found = extractFromHtml(pageHtml, targetUrl, "WitAnime");
  if (found.length > 0) return found;
  return [{ url: targetUrl, label: "WitAnime", referer: animeUrl, isDirectStream: false }];
}
