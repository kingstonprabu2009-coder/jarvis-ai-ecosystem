from pathlib import Path

ROOT = Path(__file__).parent
SOURCE = (ROOT / "src" / "index.ts").read_text()
WRANGLER = (ROOT / "wrangler.toml").read_text()
MIGRATION = (ROOT / "migrations" / "0005_auth_rate_limits.sql").read_text()

def test_cors_has_no_wildcard_fallback():
    assert 'env.JARVIS_ALLOWED_ORIGIN||"*"' not in SOURCE
    assert 'requested===configured?requested:null' in SOURCE

def test_owner_bootstrap_has_no_hardcoded_email_fallback():
    assert 'kingstonprabu2009@gmail.com' not in SOURCE
    assert 'JARVIS_OWNER_EMAIL =' not in WRANGLER
    assert 'if(!ownerEmail)' in SOURCE

def test_auth_routes_have_rate_limits_and_migration():
    assert 'authAttemptAllowed(req,env,"login",900,10,internalTestIp)' in SOURCE
    assert 'authAttemptAllowed(req,env,"register",3600,5,internalTestIp)' in SOURCE
    assert 'PRIMARY KEY (ip_hash, action)' in MIGRATION

def test_restricted_actions_keep_worker_safety_gate():
    assert 'function isBlocked(s:string)' in SOURCE


def test_model_response_extraction_uses_first_non_empty_supported_shape():
    assert 'function extractModelText(out:any)' in SOURCE
    assert 'out?.response,out?.choices?.[0]?.message?.content,out?.result?.response,out?.output_text,out?.text,out?.response?.text,out?.result?.response?.text' in SOURCE
    assert 'candidates.find((value:any)=>typeof value==="string"&&value.trim().length>0)' in SOURCE


def test_internal_auth_self_test_uses_isolated_trusted_rate_limit_identity():
    assert 'async function route(req:Request,env:Env,internalTestIp?:string)' in SOURCE
    assert 'authAttemptAllowed(req,env,"register",3600,5,internalTestIp)' in SOURCE
    assert 'authAttemptAllowed(req,env,"login",900,10,internalTestIp)' in SOURCE
    assert '),env,testClientIp)' in SOURCE


def test_internal_auth_self_test_cleans_its_rate_limit_probe_row():
    assert 'testClientIp="ci-"+token()' in SOURCE
    assert 'DELETE FROM auth_rate_limits WHERE ip_hash=?' in SOURCE
