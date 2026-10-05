'use strict';

const { mkdir, writeFile } = require('fs/promises');
const path = require('path');

/**
 * semantic-release prepare step that writes patches-bundle.json, the release
 * descriptor Morphe Manager reads from each release.
 *
 * Replaces the releaseJson feature of the changelog plugin previously used:
 *   { "releaseJson": { "path", "downloadUrlTemplate", "signatureUrlTemplate" } }
 */
module.exports = async (pluginConfig, context) => {
  const { cwd, nextRelease, logger, options } = context;
  const { notes, version } = nextRelease;
  if (!version || !notes) return;

  const releaseJson = {
    path: 'patches-bundle.json',
    downloadUrlTemplate:
      'https://github.com/${owner}/${repo}/releases/download/v${version}/patches-${version}.mpp',
    signatureUrlTemplate: '',
    enabled: true,
    ...pluginConfig.releaseJson,
  };
  if (!releaseJson.enabled) return;

  const httpsMatch = options.repositoryUrl.match(/github\.com[/:]([^/]+)\/([^/.]+)/);
  if (!httpsMatch) {
    throw new Error(`Cannot derive owner/repo from repositoryUrl: ${options.repositoryUrl}`);
  }
  const [, owner, repo] = httpsMatch;

  const applyTemplate = (template) =>
    template
      .replace(/\$\{version\}/g, version)
      .replace(/\$\{owner\}/g, owner)
      .replace(/\$\{repo\}/g, repo);

  const releaseData = {
    created_at: new Date().toISOString().replace(/\.\d{3}Z$/, ''),
    description: notes.trim(),
    download_url: applyTemplate(releaseJson.downloadUrlTemplate),
    signature_download_url: applyTemplate(releaseJson.signatureUrlTemplate),
    version,
  };

  const target = path.resolve(cwd, releaseJson.path);
  await mkdir(path.dirname(target), { recursive: true });
  await writeFile(target, `${JSON.stringify(releaseData, null, 2)}\n`);
  logger.log('Wrote %s for v%s', releaseJson.path, version);
};
