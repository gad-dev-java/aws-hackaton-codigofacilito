import {defineConfig,devices} from '@playwright/test';
export default defineConfig({
  testDir:'./e2e',testMatch:'capture-accessibility.spec.ts',fullyParallel:false,retries:0,
  reporter:[['list'],['html',{open:'never'}]],use:{baseURL:'http://localhost:4200',trace:'retain-on-failure'},
  projects:[{name:'chromium',use:{...devices['Desktop Chrome']}},{name:'webkit',use:{...devices['Desktop Safari']}}],
  webServer:{command:'node ../scripts/serve-artifact.mjs --directory ../../web --port 4200',url:'http://localhost:4200',reuseExistingServer:false,timeout:30000}
});
