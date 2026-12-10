import { BaseProvider } from '@omss/framework';
import type {
    ProviderCapabilities,
    ProviderMediaObject,
    ProviderResult,
    Source
} from '@omss/framework';
import * as cheerio from 'cheerio';

export class EgyDeadProvider extends BaseProvider {
    readonly id = 'egydead';
    readonly name = 'EgyDead';
    readonly enabled = true;
    readonly BASE_URL = 'https://tv11.egydead.live';
    readonly HEADERS = {
        'User-Agent':
            'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0.0.0 Safari/537.36',
        Referer: `${this.BASE_URL}/h2/`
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
            if (!title) return this.emptyResult();

            const searchUrl = `${this.BASE_URL}/?s=${encodeURIComponent(title)}`;
            const searchHtml = await this.fetchHtml(searchUrl);
            if (!searchHtml) return this.emptyResult();

            const $search = cheerio.load(searchHtml);
            const itemUrl = $search('.movieItem a, .posts-list a').first().attr('href');
            if (!itemUrl) return this.emptyResult();

            const itemHtml = await this.fetchHtml(itemUrl);
            if (!itemHtml) return this.emptyResult();

            const $item = cheerio.load(itemHtml);
            const sources: Source[] = [];

            $item('.serversList li, iframe[src^="http"]').each((_, el) => {
                const rawUrl = $item(el).attr('data-link') || $item(el).attr('src');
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

            return { sources, subtitles: [], diagnostics: [] };
        } catch {
            return this.emptyResult();
        }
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

    private emptyResult(): ProviderResult {
        return { sources: [], subtitles: [], diagnostics: [] };
    }
}
