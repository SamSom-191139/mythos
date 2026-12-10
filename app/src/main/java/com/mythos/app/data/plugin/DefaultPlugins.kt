package com.mythos.app.data.plugin

object DefaultPlugins {

    private val WITANIME_JS = """
        // @id witanime
        // @name WitAnime
        // @version 1.1.0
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
            var epRegex = new RegExp("href=[\"'](https?:\\/\\/witanime\\.site\\/episode\\/[^\"']*(?:episode-|%d8%a7%d9%84%d8%ad%d9%84%d9%82%d8%a9-|\\u0627\\u0644\\u062d\\u0644\\u0642\\u0629-)" + media.episode + "(?:[^0-9\"']|$)[^\"']*)[\"']", "i");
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
    """.trimIndent()

    private val ANIME4UP_JS = """
        // @id anime4up
        // @name Anime4Up
        // @version 1.1.0
        // @category ANIME

        async function getStreams(media) {
          var base = "https://animee4up.com";
          var res = await fetch(base + "/?s=" + encodeURIComponent(media.title), {
            headers: { "Referer": base + "/" }
          });
          if (!res.ok) return [];
          var searchHtml = await res.text();

          var animeMatch = searchHtml.match(/href=["'](https?:\/\/animee4up\.com\/anime\/[^"']+)["']/i);
          if (!animeMatch) return [];
          var animeUrl = animeMatch[1];

          var animeRes = await fetch(animeUrl, { headers: { "Referer": base + "/" } });
          if (!animeRes.ok) return [];
          var animeHtml = await animeRes.text();

          var targetUrl = animeUrl;
          if (media.type === "TV" && media.episode) {
            var epRegex = new RegExp("href=[\"'](https?:\\/\\/animee4up\\.com\\/episode\\/[^\"']*(?:episode-|%d8%a7%d9%84%d8%ad%d9%84%d9%82%d8%a9-|\\u0627\\u0644\\u062d\\u0644\\u0642\\u0629-)" + media.episode + "(?:[^0-9\"']|$)[^\"']*)[\"']", "i");
            var epMatch = animeHtml.match(epRegex);
            if (epMatch) {
              targetUrl = epMatch[1];
            } else {
              var anyEp = animeHtml.match(/href=["'](https?:\/\/animee4up\.com\/episode\/[^"']+)["']/i);
              if (anyEp) targetUrl = anyEp[1];
            }
          } else {
            var firstEp = animeHtml.match(/href=["'](https?:\/\/animee4up\.com\/episode\/[^"']+)["']/i);
            if (firstEp) targetUrl = firstEp[1];
          }

          var epRes = await fetch(targetUrl, { headers: { "Referer": animeUrl } });
          if (!epRes.ok) return [];
          var pageHtml = await epRes.text();
          var found = extractFromHtml(pageHtml, targetUrl, "Anime4Up");
          if (found.length > 0) return found;
          return [{ url: targetUrl, label: "Anime4Up", referer: animeUrl, isDirectStream: false }];
        }
    """.trimIndent()

    private val AKWAM_JS = """
        // @id akwam
        // @name Akwam
        // @version 1.1.0
        // @category MOVIES_TV

        async function getStreams(media) {
          var base = "https://akwam.ss";
          var res = await fetch(base + "/search?q=" + encodeURIComponent(media.title), {
            headers: { "Referer": base + "/" }
          });
          if (!res.ok) return [];
          var searchHtml = await res.text();

          var pattern = media.type === "TV"
            ? /href=["'](https?:\/\/akwam\.ss\/series\/[^"']+)["']/i
            : /href=["'](https?:\/\/akwam\.ss\/movie\/[^"']+)["']/i;
          var entryMatch = searchHtml.match(pattern);
          if (!entryMatch) return [];
          var entryUrl = entryMatch[1];

          var entryRes = await fetch(entryUrl, { headers: { "Referer": base + "/" } });
          if (!entryRes.ok) return [];
          var entryHtml = await entryRes.text();

          var targetUrl = entryUrl;
          var pageHtml = entryHtml;
          if (media.type === "TV" && media.episode) {
            var epRegex = new RegExp("href=[\"'](https?:\\/\\/akwam\\.ss\\/episode\\/[^\"']*-" + media.episode + "(?:[^0-9\"']|$)[^\"']*)[\"']", "i");
            var epMatch = entryHtml.match(epRegex);
            if (epMatch) {
              targetUrl = epMatch[1];
              var epRes = await fetch(targetUrl, { headers: { "Referer": entryUrl } });
              if (epRes.ok) pageHtml = await epRes.text();
            }
          }

          var found = extractFromHtml(pageHtml, targetUrl, "Akwam");
          if (found.length > 0) return found;
          return [{ url: targetUrl, label: "Akwam", referer: entryUrl, isDirectStream: false }];
        }
    """.trimIndent()

    private val FMOVIE_JS = """
        // @id fmovie
        // @name FMovies (4K)
        // @version 1.0.0
        // @category MOVIES_TV

        async function getStreams(media) {
          var base = "https://fmovie.cab";
          var res = await fetch(base + "/?s=" + encodeURIComponent(media.title), {
            headers: { "Referer": base + "/" }
          });
          if (!res.ok) return [];
          var searchHtml = await res.text();

          var match = searchHtml.match(/href=["'](https?:\/\/fmovie\.cab\/[^"']+)["']/i);
          if (!match) return [];
          var targetUrl = match[1];

          var pageRes = await fetch(targetUrl, { headers: { "Referer": base + "/" } });
          if (!pageRes.ok) return [];
          var pageHtml = await pageRes.text();
          var found = extractFromHtml(pageHtml, targetUrl, "FMovies");
          if (found.length > 0) return found;
          return [{ url: targetUrl, label: "FMovies", referer: base + "/", isDirectStream: false }];
        }
    """.trimIndent()

    private val CINEBY_JS = """
        // @id cineby
        // @name Cineby
        // @version 1.0.0
        // @category ALL

        async function getStreams(media) {
          var base = "https://cineby.tech";
          var pageUrl = media.type === "TV"
            ? base + "/tv/" + media.tmdbId + "/" + media.season + "/" + media.episode
            : base + "/movie/" + media.tmdbId;
          return [{
            url: pageUrl,
            label: "Cineby",
            referer: base + "/",
            isDirectStream: false
          }];
        }
    """.trimIndent()

    private val VIXSRC_JS = """
        // @id vixsrc
        // @name VixSrc
        // @version 1.2.0
        // @category ALL

        async function getStreams(media) {
          var base = "https://vixsrc.to";
          var pageUrl = media.type === "TV"
            ? base + "/tv/" + media.tmdbId + "/" + media.season + "/" + media.episode
            : base + "/movie/" + media.tmdbId;
          return [{
            url: pageUrl,
            label: "VixSrc",
            referer: base + "/",
            isDirectStream: false
          }];
        }
    """.trimIndent()

    val ALL_DEFAULT_PLUGINS: List<MythosPlugin> = listOf(
        MythosPlugin.fromScript(WITANIME_JS),
        MythosPlugin.fromScript(ANIME4UP_JS),
        MythosPlugin.fromScript(AKWAM_JS),
        MythosPlugin.fromScript(FMOVIE_JS),
        MythosPlugin.fromScript(CINEBY_JS),
        MythosPlugin.fromScript(VIXSRC_JS)
    )
}
