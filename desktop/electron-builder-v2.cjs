const path = require('node:path')

module.exports = {
  appId: 'com.personalworkbench.v2',
  productName: 'Personal Workbench V2',
  artifactName: 'Personal-Workbench-V2-${version}-${arch}.${ext}',
  directories: {
    output: 'dist/v2',
  },
  extraMetadata: {
    name: 'personal-workbench-v2',
    version: '2.0.0',
    description: 'Personal Workbench V2 isolated Mac client',
    main: 'v2-main.js',
  },
  files: [
    'v2-main.js',
    'v2-local-server.js',
    'preload.js',
    'local-index.js',
    'security.js',
    'package.json',
  ],
  extraResources: [
    {
      from: path.resolve(__dirname, '../frontend/dist'),
      to: 'v2-renderer',
    },
  ],
  asar: true,
  npmRebuild: false,
  mac: {
    category: 'public.app-category.productivity',
    target: [
      'zip',
    ],
    hardenedRuntime: false,
    gatekeeperAssess: false,
  },
}
