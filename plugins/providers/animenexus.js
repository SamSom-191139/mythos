// @id animenexus
// @name Anime Nexus
// @version 1.0.0
// @category ANIME

async function getStreams(media) {
  var base = "https://anime.nexus";
  var searchUrl = base + "/library?search=" + encodeURIComponent(media.title);
  return [{
    url: searchUrl,
    label: "Anime Nexus",
    referer: base + "/",
    isDirectStream: false
  }];
}
