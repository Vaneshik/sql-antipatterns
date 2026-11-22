"""Authored workflow; scheduling/recovery are native LangGraph operations."""
import os,sys,json,sqlite3,hashlib
from pathlib import Path
from typing import TypedDict
from langgraph.graph import StateGraph,START,END
from langgraph.checkpoint.sqlite import SqliteSaver
b=Path(__file__).resolve().parent
case,mode=sys.argv[1:];root=b/case;root.mkdir(exist_ok=True)
class State(TypedDict, total=False):
    task_id:str
    version:str
    values:list[int]
    total:int
    artifact:str
def event(name,**extra):
    with (root/'events.jsonl').open('a') as f:
        f.write(json.dumps({'event':name,**extra})+'\n');f.flush();os.fsync(f.fileno())
def read_input(s):
    event('input',task_id=s['task_id']);return {'version':'v1'}
def analyze(s):
    event('analysis',task_id=s['task_id']);return {'total':sum(s['values'])}
def publish(s):
    event('publish_attempt',task_id=s['task_id'])
    payload={k:s[k] for k in ['task_id','version','total']}
    # Fake external tool: committed separate durable DB, no shared transaction with checkpoint.
    with sqlite3.connect(root/'effects.sqlite') as db:
        db.execute('PRAGMA synchronous=FULL')
        db.execute('CREATE TABLE IF NOT EXISTS publications(seq INTEGER PRIMARY KEY,task_id TEXT,version TEXT,payload TEXT)')
        db.execute('INSERT INTO publications(task_id,version,payload) VALUES(?,?,?)',(s['task_id'],s['version'],json.dumps(payload,sort_keys=True)))
        db.commit()
    artifact=root/'report-v1.json'
    with artifact.open('w') as f:
        json.dump(payload,f,sort_keys=True);f.write('\n');f.flush();os.fsync(f.fileno())
    event('effect_committed',task_id=s['task_id'])
    if case=='crash' and not (root/'fault-fired').exists():
        with (root/'fault-fired').open('w') as f:f.write('after effect before node return');f.flush();os.fsync(f.fileno())
        event('hard_exit_before_publish_return');os._exit(17)
    return {'artifact':str(artifact)}
builder=StateGraph(State)
for name,fn in [('input',read_input),('analysis',analyze),('publish',publish)]:builder.add_node(name,fn)
builder.add_edge(START,'input');builder.add_edge('input','analysis');builder.add_edge('analysis','publish');builder.add_edge('publish',END)
config={'configurable':{'thread_id':'report185/v1'}}
with SqliteSaver.from_conn_string(str(root/'checkpoints.sqlite')) as saver:
    graph=builder.compile(checkpointer=saver)
    if mode!='inspect':
        data={'task_id':'report185/v1','values':[2,3,5]} if mode=='start' else None
        event('invoke',mode=mode)
        result=graph.invoke(data,config,durability='sync')
        event('invoke_returned',result=result)
    state=graph.get_state(config)
    history=[{'values':x.values,'next':list(x.next),'checkpoint_id':x.config['configurable'].get('checkpoint_id')} for x in graph.get_state_history(config)]
    observed={'case':case,'mode':mode,'values':state.values,'next':list(state.next),'history':history}
    if (root/'effects.sqlite').exists():
        with sqlite3.connect(root/'effects.sqlite') as db:observed['effects']=list(db.execute('SELECT seq,task_id,version,payload FROM publications ORDER BY seq'))
    observed['artifact']=json.loads((root/'report-v1.json').read_text()) if (root/'report-v1.json').exists() else None
    print(json.dumps(observed,indent=2))
