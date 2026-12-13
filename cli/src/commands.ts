type Output = 'json' | 'download' | 'sse' | 'rss';
type Operation = {
  method: 'GET' | 'POST' | 'PUT' | 'DELETE'; path: string; output?: Output;
  query?: string; input?: 'data' | 'markdown' | 'article' | 'upload' | 'login' | 'password' | 'order' | 'name';
  yes?: boolean; confirmationParam?: string; uploadLimit?: number; select?: 'tracks'; signOut?: boolean;
};

const publicPath = '/api/public';
const admin = '/api/admin';
const presentation = `${admin}/settings/site/presentation`;
const profile = `${admin}/profile`;
const articles = `${admin}/articles`;
const music = `${presentation}/music`;
const formats = Object.freeze({ json: 'json', download: 'download', sse: 'sse', rss: 'rss' } as const);
const get = (path: string, query?: string, output?: Output): Operation => ({ method: 'GET', path, query, output });
const post = (path: string, input?: Operation['input'], extra?: Partial<Operation>): Operation => ({ method: 'POST', path, input, ...extra });
const put = (path: string, input: Operation['input'] = 'data'): Operation => ({ method: 'PUT', path, input });
const remove = (path: string): Operation => ({ method: 'DELETE', path, yes: true });
const download = (path: string): Operation => get(path, undefined, formats.download);
const upload = (path: string, uploadLimit: number): Operation => post(path, 'upload', { uploadLimit });
const articleQuery = 'keyword category-id tag-id sort page size';

export const commands: Record<string, Operation> = Object.assign(Object.create(null), {
  'public site': get(`${publicPath}/site`),
  'public home': get(`${publicPath}/home`),
  'public about': get(`${publicPath}/about`),
  'public articles': get(`${publicPath}/articles`, articleQuery),
  'public article': get(`${publicPath}/articles/:id`),
  'public preview': get(`${publicPath}/preview/:token`),
  'public archives': get(`${publicPath}/archives`),
  'public categories': get(`${publicPath}/categories`),
  'public tags': get(`${publicPath}/tags`),
  'public comments': get(`${publicPath}/articles/:id/comments`),
  'public comment': post(`${publicPath}/articles/:id/comments`, 'data', { yes: true }),
  'public status-options': get(`${publicPath}/status-options`),
  'public rss': get('/rss.xml', undefined, formats.rss),
  'public stats': get(`${publicPath}/site/stats`),
  'public dashboard': get(`${publicPath}/site/dashboard`),
  'public watch': get(`${publicPath}/site/stats/stream`, undefined, formats.sse),
  'public typewriter': get(`${publicPath}/typewriter`),
  'public playlist': { ...get(`${publicPath}/site`), select: 'tracks' },
  'public music': download(`${publicPath}/music/:id`),
  'public attachment': download('/media/:filename'),
  'public site-avatar': download('/media/site-avatar/:filename'),
  'public profile-avatar': download('/media/profile-avatar/:filename'),

  'config check': get(profile),
  'auth login': post('/api/auth/login', 'login'),
  'auth status': get(profile),
  'auth logout': post(`${profile}/logout`, undefined, { signOut: true }),
  'profile get': get(profile),
  'profile set': put(profile),
  'profile avatar-upload': upload(`${profile}/avatar`, 5),
  'profile password': { ...put(`${profile}/password`, 'password'), yes: true, signOut: true },
  'dashboard': get(`${admin}/dashboard`),
  'diagnostics': get(`${admin}/diagnostics`),
  'backup create': { method: 'POST', path: `${admin}/backups`, output: 'download', yes: true, confirmationParam: 'confirm' },
  'backup restore': { ...upload(`${admin}/backups/restore`, 100), yes: true, confirmationParam: 'confirm' },

  'article list': get(articles, `${articleQuery} status from to`),
  'article get': get(`${articles}/:id`),
  'article preview': get(`${articles}/:id`),
  'article create': post(articles, 'article'),
  'article update': { ...put(`${articles}/:id`, 'article'), yes: true },
  'article publish': post(`${articles}/:id/publish`, undefined, { query: 'pinned', yes: true }),
  'article withdraw': post(`${articles}/:id/withdraw`, undefined, { yes: true }),
  'article pin': post(`${articles}/:id/pin?pinned=true`, undefined, { yes: true }),
  'article unpin': post(`${articles}/:id/pin?pinned=false`, undefined, { yes: true }),
  'article delete': remove(`${articles}/:id`),
  'article versions': get(`${articles}/:id/versions`),
  'article schedule': put(`${articles}/:id/operations`, 'data'),
  'article operations': get(`${articles}/:id/operations`),
  'article preview-link': post(`${articles}/:id/preview-link`, undefined, { yes: true }),

  'category list': get(`${admin}/categories`),
  'category create': post(`${admin}/categories`, 'data'),
  'category update': put(`${admin}/categories/:id`),
  'category delete': remove(`${admin}/categories/:id`),
  'tag list': get(`${admin}/tags`),
  'tag create': post(`${admin}/tags`, 'data'),
  'tag update': put(`${admin}/tags/:id`),
  'tag delete': remove(`${admin}/tags/:id`),

  'comment list': get(`${admin}/comments`, 'status page size article-id from to'),
  'comment approve': post(`${admin}/comments/:id/moderate?action=approve`, undefined, { yes: true }),
  'comment reject': post(`${admin}/comments/:id/moderate?action=reject`, undefined, { yes: true }),
  'comment delete': remove(`${admin}/comments/:id`),
  'comment rules-get': get(`${admin}/comments/keyword-rules`),
  'comment rules-status': get(`${admin}/comments/keyword-rules/enabled`),
  'comment rules-set': put(`${admin}/comments/keyword-rules`),
  'comment rules-enable': post(`${admin}/comments/keyword-rules/enable`, undefined, { yes: true }),
  'comment rules-disable': post(`${admin}/comments/keyword-rules/disable`, undefined, { yes: true }),
  'attachment list': get(`${admin}/attachments`, 'page kind keyword from to'),
  'attachment upload': upload(`${admin}/attachments`, 20),
  'attachment download': download(`${admin}/attachments/files/:filename`),
  'attachment rename': put(`${admin}/attachments/:id`, 'name'),
  'attachment delete': remove(`${admin}/attachments/:id`),

  'site identity-get': get(`${admin}/settings/site/identity`),
  'site identity-set': put(`${admin}/settings/site/identity`),
  'site settings-get': get(`${admin}/settings/site`),
  'site settings-set': put(`${admin}/settings/site`),
  'site avatar-get': get(`${admin}/settings/site/avatar`),
  'site avatar-set': put(`${admin}/settings/site/avatar`),
  'site avatar-upload': upload(`${admin}/settings/site/avatar`, 5),
  'site about-get': get(`${presentation}/about`),
  'site about-set': put(`${presentation}/about`, 'markdown'),
  'site typewriter-get': get(`${admin}/settings/typewriter`),
  'site typewriter-set': put(`${admin}/settings/typewriter`),
  'music list': { ...get(presentation), select: 'tracks' },
  'music upload': { ...upload(music, 100), yes: true },
  'music rename': put(`${music}/:id/name`, 'name'),
  'music order': put(`${music}/order`, 'order'),
  'music remove': remove(`${music}/:id`),
});

export type { Operation };
