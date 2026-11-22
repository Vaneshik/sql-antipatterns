"""Authored finite comparison-scope witness; exact counts, no SQL/causal claim.
Run: python3 cohort-witness.py > cohort-witness-result.json
"""
import json
from fractions import Fraction
before={'established':{'positive':20,'total':100}}
after={'established':{'positive':20,'total':100},'new':{'positive':80,'total':100}}
def rate(groups):return Fraction(sum(x['positive'] for x in groups.values()),sum(x['total'] for x in groups.values()))
shared=set(before)&set(after)
raw=rate(after)-rate(before)
comparable=rate({k:after[k] for k in shared})-rate({k:before[k] for k in shared})
print(json.dumps({'origin':'AUTHORED finite arithmetic witness, not an independent dataset or empirical task outcome','before':before,'after':after,'raw_before_rate':str(rate(before)),'raw_after_rate':str(rate(after)),'raw_delta':str(raw),'shared_locations':sorted(shared),'shared_location_delta':str(comparable),'predeclared_task_contracts':[{'question':'Change in rate across all locations actually present in each period','required_scope':'raw','expected_delta':'3/10'},{'question':'Change in rate restricted to locations present in both periods','required_scope':'shared locations only','expected_delta':'0'}],'interpretation':'Same data, different explicit scope questions yield different correct descriptive differences. Automatically aligning locations can erase the all-population change. Preserve both recipes and labels; do not infer which question the analyst intends.','limits':'No hypothesis test, seasonal adjustment, rate-standardization algorithm, causal attribution or user-utility measurement. No automatic cohort selection is validated.'},ensure_ascii=False,indent=2))
