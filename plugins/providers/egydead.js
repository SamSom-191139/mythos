// @id egydead
// @name EgyDead
// @version 1.0.0
// @category MOVIES_TV

async function getStreams(media) {
  var base = "https://tv11.egydead.live";
  var searchUrl = base + "/?s=" + encodeURIComponent(media.title);
  var res = await fetch(searchUrl, {
    headers: { "Referer": base + "/h2/" }
  });
  if (!res.ok) return [];
  var searchHtml = await res.text();

  var match = searchHtml.match(/href=["'](https?:\/\/[^"']*egydead[^"']+\/[^"']+)["']/i);
  if (!match) return [];
  var targetUrl = match[1];

  var pageRes = await fetch(targetUrl, { headers: { "Referer": searchUrl } });
  if (!pageRes.ok) return [];
  var pageHtml = await pageRes.text();

  var found = extractFromHtml(pageHtml, targetUrl, "EgyDead");
  if (found.length > 0) return found;
  return [{ url: targetUrl, label: "EgyDead", referer: searchUrl, isDirectStream: false }];
}
