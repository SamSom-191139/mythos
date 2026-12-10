import { BaseProvider } from '@omss/framework';
import type {
    ProviderCapabilities,
    ProviderMediaObject,
    ProviderResult,
    Source
} from '@omss/framework';
import * as cheerio from 'cheerio';

export class AkwamProvider extends BaseProvider {
    readonly id = 'akwam';
    readonly name = 'Akwam';
    readonly enabled = true;
    readonly BASE_URL = 'https://akwam.ss';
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
            if (!title) return this.emptyResult();

            const searchUrl = `${this.BASE_URL}/search?q=${encodeURIComponent(title)}`;
            const searchHtml = await this.fetchHtml(searchUrl);
            if (!searchHtml) return this.emptyResult();

            const $search = cheerio.load(searchHtml);
            const pathFilter = media.type === 'tv' ? 'a[href*="/series/"]' : 'a[href*="/movie/"]';
            const entryUrl = $search(pathFilter)
                .first()
                .attr('href')
                || $search('.entry-box a[href^="http"]').first().attr('href');

            if (!entryUrl || entryUrl === 'javascript:;') return this.emptyResult();

            const entryHtml = await this.fetchHtml(entryUrl);
            if (!entryHtml) return this.emptyResult();

            const $entry = cheerio.load(entryHtml);
            let watchPageUrl = entryUrl;

            if (media.type === 'tv' && media.e) {
                const epLink = $entry(`a[href*="/episode/"]`)
                    .filter((_, el) => {
                        const text = $entry(el).text();
                        const href = $entry(el).attr('href') || '';
                        return text.includes(`${media.e}`) || href.includes(`-${media.e}`);
                    })
                    .first()
                    .attr('href');
                if (epLink) watchPageUrl = epLink;
            }

            const watchHtml = watchPageUrl === entryUrl ? entryHtml : await this.fetchHtml(watchPageUrl);
            if (!watchHtml) return this.emptyResult();

            const $watch = cheerio.load(watchHtml);
            const sources: Source[] = [];

            $watch('a[href*="/watch/"], a.link-btn[href^="http"], video source').each((_, el) => {
                const rawUrl = $watch(el).attr('src') || $watch(el).attr('href');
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
