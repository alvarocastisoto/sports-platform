module.exports = {
  '/api/**': { target: process.env['SPORTS_GATEWAY'] || 'http://127.0.0.1:8080' },
};
