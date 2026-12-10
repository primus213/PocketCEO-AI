require('dotenv').config();
const { createApp } = require('./src/app');

const PORT = Number(process.env.PORT || 3000);
const { app } = createApp();

if (require.main === module) {
  app.listen(PORT, () => {
    console.log(`PocketCEO AI Web Admin listening on port ${PORT}`);
  });
}

module.exports = app;
