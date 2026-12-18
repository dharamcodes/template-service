/**
 * Shared Bruno configuration and variable/token helper for Template Service regression
 * and manual raw contract requests.
 *
 * Usage in Bruno requests / collection.bru (requires `--sandbox=developer` in CLI v3+):
 *   const config = require('./configuration.js');
 *   config.initVariables(bru);
 */

const DEFAULTS = {
  baseUrl: 'http://localhost:8081',
  defaultPassword: 'TestPassword123',
  updatedPassword: 'UpdatedPassword123!',
  defaultPhoneNumber: '9876543210'
};

function getShared(bru, key) {
  return bru.getVar(key) || bru.getEnvVar(key) || '';
}

function setShared(bru, key, value) {
  const stringVal = value === undefined || value === null ? '' : String(value);
  bru.setVar(key, stringVal);
  return stringVal;
}

function ensureVar(bru, key, fallbackValue) {
  const existing = getShared(bru, key);
  if (!existing) {
    return setShared(bru, key, fallbackValue);
  }
  bru.setVar(key, existing);
  return existing;
}

/**
 * Initializes all shared run identifiers, test user identities, credentials,
 * and resource tracking keys once per collection execution.
 */
function initVariables(bru) {
  ensureVar(bru, 'baseUrl', DEFAULTS.baseUrl);
  ensureVar(bru, 'managementUrl', getShared(bru, 'baseUrl') || DEFAULTS.baseUrl);

  let runId = getShared(bru, 'runId');
  if (!runId) {
    runId = `${Date.now().toString(36)}${Math.random().toString(36).slice(2, 6)}`;
    setShared(bru, 'runId', runId);
  }

  // Admin user (credentials supplied externally via --env-var / runtime env; never hardcoded)
  ensureVar(bru, 'adminUser', '');
  ensureVar(bru, 'adminPassword', '');

  // Primary user
  ensureVar(bru, 'primaryUser', `bruno_primary_${runId}`);
  ensureVar(bru, 'primaryEmail', `bruno_primary_${runId}@example.com`);
  ensureVar(bru, 'primaryPassword', DEFAULTS.defaultPassword);
  ensureVar(bru, 'primaryUpdatedPassword', DEFAULTS.updatedPassword);

  // Secondary user (for cross-user BOLA / IDOR 403/404 isolation checks)
  ensureVar(bru, 'secondaryUser', `bruno_secondary_${runId}`);
  ensureVar(bru, 'secondaryEmail', `bruno_secondary_${runId}@example.com`);
  ensureVar(bru, 'secondaryPassword', DEFAULTS.defaultPassword);

  // Disposable user (for self-deactivation lifecycle)
  ensureVar(bru, 'disposableUser', `bruno_disposable_${runId}`);
  ensureVar(bru, 'disposableEmail', `bruno_disposable_${runId}@example.com`);
  ensureVar(bru, 'disposablePassword', DEFAULTS.defaultPassword);

  // Account variables
  ensureVar(bru, 'accountEmail', `acct_${runId}@example.com`);
  ensureVar(bru, 'accountUpdatedEmail', `acct_upd_${runId}@example.com`);
  ensureVar(bru, 'accountPhone', DEFAULTS.defaultPhoneNumber);
}

/**
 * Extracts a JWT token from a login response and stores it in
 * collection runtime vars for the current run.
 */
function storeAuthToken(bru, res, targetVar = 'jwtToken') {
  const body = res.getBody();
  if (res.getStatus() === 200 && body && body.token) {
    setShared(bru, targetVar, body.token);
  }
}

/**
 * Asserts the standard Template Service AppErrorModel payload structure.
 */
function assertErrorResponse(expect, res, expectedStatus, expectedErrorCode) {
  expect(res.getStatus()).to.equal(expectedStatus);
  const body = res.getBody();
  expect(body).to.be.an('object');
  expect(body.errorCode).to.equal(expectedErrorCode);
  expect(body.message).to.be.a('string').and.not.be.empty;
  expect(body.timestamp).to.be.a('string').and.not.be.empty;
}

module.exports = {
  DEFAULTS,
  getShared,
  setShared,
  ensureVar,
  initVariables,
  storeAuthToken,
  assertErrorResponse
};
