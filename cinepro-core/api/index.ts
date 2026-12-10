import { OMSSServer } from '@omss/framework';
import 'dotenv/config';
import fs from 'node:fs';
import { fileURLToPath } from 'node:url';
import path from 'node:path';
import type { IncomingMessage, ServerResponse } from 'node:http';
import { knownThirdPartyProxies } from '../src/thirdPartyProxies.js';
import { streamPatterns } from '../src/streamPatterns.js';

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);

let readyPromise: Promise<OMSSServer> | null = null;

async function getServer(): Promise<OMSSServer> {
    if (!readyPromise) {
        readyPromise = (async () => {
            const server = new OMSSServer({
                name: 'CinePro',
                version: '1.0.0',
                host: '0.0.0.0',
                port: Number(process.env.PORT ?? 3000),
                publicUrl: process.env.PUBLIC_URL,
                cache: {
                    type: (process.env.CACHE_TYPE as 'memory' | 'redis') ?? 'memory',
                    ttl: {
                        sources: 60 * 60,
                        subtitles: 60 * 60 * 24
                    }
                },
                tmdb: {
                    apiKey: process.env.TMDB_API_KEY ?? '',
                    cacheTTL: 24 * 60 * 60
                },
                proxyConfig: {
                    knownThirdPartyProxies,
                    streamPatterns
                },
                cors: {
                    origin: process.env.CORS_ORIGIN ?? '*',
                    methods: ['GET', 'OPTIONS'],
                    allowedHeaders: ['Content-Type', 'Authorization'],
                    exposedHeaders: ['Content-Range', 'Accept-Ranges', 'ETag'],
                    preflightContinue: false,
                    optionsSuccessStatus: 204
                },
                stremio: {
                    enableNativeAddon: process.env.STREMIO_ADDON === 'true',
                    stremioAddons: []
                },
                mcp: {
                    enabled: process.env.MCP_ENABLED === 'true'
                }
            });

            const registry = server.getRegistry();
            const candidates = [
                path.join(__dirname, '../dist/providers/'),
                path.join(process.cwd(), 'dist/providers/'),
                path.join(__dirname, '../src/providers/')
            ];
            const providersDir = candidates.find((p) => fs.existsSync(p)) ?? candidates[0];
            await registry.discoverProviders(providersDir);
            await server.getInstance().ready();
            return server;
        })().catch((err) => {
            readyPromise = null;
            throw err;
        });
    }
    return readyPromise;
}

export default async function handler(req: IncomingMessage, res: ServerResponse) {
    try {
        if (req.url) {
            const parsed = new URL(req.url, 'http://localhost');
            const omssPath = parsed.searchParams.get('__omss_path');
            if (omssPath) {
                parsed.searchParams.delete('__omss_path');
                const qs = parsed.searchParams.toString();
                req.url = omssPath + (qs ? `?${qs}` : '');
            } else if (req.url === '/api' || req.url.startsWith('/api?')) {
                req.url = '/' + req.url.slice(4);
            } else if (req.url.startsWith('/api/')) {
                req.url = req.url.slice(4);
            }
        }
        const server = await getServer();
        server.getInstance().server.emit('request', req, res);
    } catch (err) {
        const message = err instanceof Error ? err.message : String(err);
        res.statusCode = 500;
        res.setHeader('Content-Type', 'application/json');
        res.end(JSON.stringify({ error: 'CinePro startup failed', message }));
    }
}
