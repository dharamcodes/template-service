// Creates a least-privilege application user scoped strictly to the application database.
const dbName = process.env.MONGO_INITDB_DATABASE || 'template';
const appUser = process.env.MONGO_APP_USER || 'template_app';
const appPassword = process.env.MONGO_APP_PASSWORD;

if (!appPassword || appPassword.length < 16) {
  throw new Error('MONGO_APP_PASSWORD must be provided with at least 16 characters');
}

const appDb = db.getSiblingDB(dbName);
if (!appDb.getUser(appUser)) {
  appDb.createUser({
    user: appUser,
    pwd: appPassword,
    roles: [{ role: 'readWrite', db: dbName }]
  });
}
