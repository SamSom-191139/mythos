import { BaseProvider } from '@omss/framework';
import type {
    ProviderCapabilities,
    ProviderMediaObject,
    ProviderResult,
    Source
} from '@omss/framework';
import * as cheerio from 'cheerio';

export class WitAnimeProvider extends BaseProvider {
    readonly id = 'witanime';
    readonly name = 'WitAnime';
    readonly enabled = true;
    readonly BASE_URL = 'https://witanime.site';
    readonly HEADERS = {
        'User-Agent':
            'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0.0.0 Safari/537.36',
        Referer: this.BASE_URL
    };

    readonly capabilities: ProviderCapabilities = {
        supportedContentTypes: ['movies', 'tv']
    };

    async getMovieSources(media: ProviderMediaObject): Promise<ProviderResult> {
        return this.resolveSources(media);
    }

    async getTVSources(media: ProviderMediaObject): Promise<ProviderResult> {
        return this.resolveSources(media);
    }

    private async resolveSources(media: ProviderMediaObject): Promise<ProviderResult> {
        try {
            const title = media.title?.trim();
            if (!title) {
                return this.emptyResult();
            }

            const searchUrl = `${this.BASE_URL}/?s=${encodeURIComponent(title)}`;
            const searchHtml = await this.fetchHtml(searchUrl);
            if (!searchHtml) {
                return this.emptyResult();
            }

            const $search = cheerio.load(searchHtml);
            const animeUrl = $search('.anime-card-poster a, .anime-card-title a')
                .first()
                .attr('href');
            if (!animeUrl) {
                return this.emptyResult();
            }

            const animeHtml = await this.fetchHtml(animeUrl);
            if (!animeHtml) {
                return this.emptyResult();
            }

            const $anime = cheerio.load(animeHtml);
            const episodeNum = media.type === 'tv' ? media.e : undefined;
            const episodeUrl = episodeNum
                ? $anime(`a[href*="episode-${episodeNum}"]`).first().attr('href')
                : $anime('.episodes-card a').first().attr('href');

            const targetUrl = episodeUrl || animeUrl;
            const pageHtml = await this.fetchHtml(targetUrl);
            if (!pageHtml) {
                return this.emptyResult();
            }

            const $ep = cheerio.load(pageHtml);
            const sources: Source[] = [];

            $ep('#episode-servers li a, .server-link').each((_, el) => {
                const rawUrl = $ep(el).attr('data-ep-url') || $ep(el).attr('href');
                if (rawUrl && rawUrl.startsWith('http')) {
                    sources.push({
                        url: rawUrl,
                        type: rawUrl.includes('.m3u8') ? 'hls' : 'mp4',
                        quality: 'Auto',
                        audioTracks: [{ label: 'Arabic Sub', language: 'ara' }],
                        provider: { id: this.id, name: this.name }
                    });
                }
            });

            return {
                sources,
                subtitles: [],
                diagnostics: []
            };
        } catch {
            return this.emptyResult();
        }
    }

    private emptyResult(): ProviderResult {
        return {
            sources: [],
            subtitles: [],
            diagnostics: []
        };
    }

    private async fetchHtml(url: string): Promise<string | null> {
        try {
            const target = url.startsWith('//') ? `https:${url}` : url;
            const response = await fetch(target, { headers: this.HEADERS });
            if (!response.ok) return null;
            return await response.text();
        } catch {
            return null;
        }
    }
}
