from dataclasses import dataclass
@dataclass
class CheckResult:
    success:bool
    value:object
    attempts:int
    errors:list
def run_with_self_check(operation,verifier,retries=2):
    errors=[]
    for attempt in range(1,max(0,retries)+2):
        try:
            value=operation()
            if verifier(value): return CheckResult(True,value,attempt,errors)
            errors.append("Verifier rejected operation output")
        except Exception as exc: errors.append(f"{type(exc).__name__}: {exc}")
    return CheckResult(False,None,max(0,retries)+1,errors)
