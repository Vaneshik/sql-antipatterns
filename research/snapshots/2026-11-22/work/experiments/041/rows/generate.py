"""Bounded SQL-AST contributor query generation; not general provenance."""
import sqlglot
from sqlglot import exp

class Unsupported(ValueError): pass

def generate(sql, identity, selected_group):
    tree=sqlglot.parse_one(sql,read='postgres')
    if not isinstance(tree,exp.Select): raise Unsupported('one SELECT required')
    allowed={'expressions','from_','joins','group'}
    if any(v for k,v in tree.args.items() if k not in allowed):
        raise Unsupported('only SELECT/FROM/INNER JOIN/GROUP BY supported')
    if len(tree.expressions)!=2: raise Unsupported('one group output and one COUNT(*) required')
    group=tree.args.get('group')
    if not group or len(group.expressions)!=1 or not isinstance(group.expressions[0],exp.Column):
        raise Unsupported('one direct group column required')
    if any(v for k,v in group.args.items() if k!='expressions'):
        raise Unsupported('group modifiers unsupported')
    key=group.expressions[0]
    first=tree.expressions[0]
    if not isinstance(first,exp.Column) or first!=key: raise Unsupported('first output must be exact group key')
    measure=tree.expressions[1]
    count=measure.this if isinstance(measure,exp.Alias) else measure
    if not isinstance(count,exp.Count) or not isinstance(count.this,exp.Star) or len(list(tree.find_all(exp.AggFunc)))!=1:
        raise Unsupported('only COUNT(*) measure supported')
    # PostgreSQL parser marks ordinary COUNT(*) big_int=True; it is not a SQL modifier.
    if any(v for k,v in count.args.items() if k not in {'this','big_int'}):
        raise Unsupported('COUNT modifiers unsupported')
    frm=tree.args.get('from_')
    joins=tree.args.get('joins') or []
    if not frm or not isinstance(frm.this,exp.Table) or len(joins)!=1:
        raise Unsupported('exactly two base scan occurrences required')
    j=joins[0]
    if not isinstance(j.this,exp.Table) or j.args.get('side') or j.args.get('kind') or not j.args.get('on'):
        raise Unsupported('explicit INNER JOIN ON required')
    if any(v for k,v in j.args.items() if k not in {'this','on'}):
        raise Unsupported('join modifiers unsupported')
    scans=[frm.this,j.this]
    if any(s.db or s.catalog or not s.alias for s in scans): raise Unsupported('simple aliased table names only')
    for s in scans:
        if any(v for k,v in s.args.items() if k not in {'this','alias'}):
            raise Unsupported('table modifiers unsupported')
        if any(v for k,v in s.args['alias'].args.items() if k!='this'):
            raise Unsupported('alias column lists unsupported')
    aliases=[s.alias for s in scans]
    if len(set(aliases))!=2 or set(aliases)!=set(identity): raise Unsupported('exact occurrence identity map required')
    for s in scans:
        m=identity[s.alias]
        if m!={'table':s.name,'id_column':'id','verified_primary_key':True}:
            raise Unsupported('fixture-verified id PK binding required')
    if not key.table or key.table not in aliases: raise Unsupported('qualified group key required')
    for node in j.args['on'].walk():
        if not isinstance(node,(exp.And,exp.EQ,exp.LT,exp.Column,exp.Identifier)):
            raise Unsupported('join permits only column equality/order and AND')
        if isinstance(node,exp.Column) and (node.table not in aliases or not node.table):
            raise Unsupported('join column binding unresolved')
    if not isinstance(selected_group,str): raise Unsupported('selected text group key required')
    query=tree.copy()
    query.set('group',None)
    outputs=[exp.alias_(key.copy(),'group_value')]
    outputs += [exp.alias_(exp.column(identity[a]['id_column'],table=a),a+'_rid') for a in aliases]
    query.set('expressions',outputs)
    query.set('where',exp.Where(this=exp.NullSafeEQ(this=key.copy(),expression=exp.Literal.string(selected_group))))
    query.set('order',exp.Order(expressions=[exp.Ordered(this=exp.column(a+'_rid'),nulls_first=False) for a in aliases]))
    return {'sql':query.sql(dialect='postgres'),'selected_group':selected_group,
            'occurrences':[{'alias':s.alias,'table':s.name,'identity':s.alias+'_rid','base_id':'id'} for s in scans],
            'group_expression':key.sql(dialect='postgres'),'measure':'COUNT(*)',
            'semantics':'one evidence row per joined input tuple; do not DISTINCT tuple identities or support sets',
            'not_provided':['why-not','causal minimality','general SQL provenance','warning truth','business intent']}
