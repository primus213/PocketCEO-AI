module.exports = {
  apps: [
    {
      name: "pocketceo-web-admin",
      script: "server.js",
      instances: 1,
      autorestart: true,
      watch: false,
      env: {
        NODE_ENV: "production",
        PORT: 3000,
        ADMIN_EMAIL: "traxxiontech@gmail.com"
      }
    }
  ]
};
