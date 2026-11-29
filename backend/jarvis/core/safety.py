import re
BLOCKED=("com.google.android.apps.wallet","com.google.android.apps.walletnfcrel","com.google.android.apps.nbu.paisa.user","com.phonepe","com.paytm","net.one97.paytm","com.paypal.android.p2pmobile","com.sbi","com.icicibank","com.hdfcbank")
FINANCIAL=re.compile(r"\b(pay|payment|transfer money|banking|upi|send money|withdraw|deposit money|trade stocks)\b",re.I)
def is_blocked_package(package_name):
    p=package_name.strip().lower()
    return any(p==x or p.startswith(x+".") for x in BLOCKED)
def authorize_action(action,package_name=None):
    if package_name and is_blocked_package(package_name): return False,"Blocked: banking and payment apps are outside JARVIS control."
    if FINANCIAL.search(action): return False,"Blocked: JARVIS does not perform financial transactions."
    return True,"Allowed by basic action policy."
