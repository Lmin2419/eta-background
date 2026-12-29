"""逐手核对：PANG 认出来的手牌和公共牌，对不对得上游戏自己的牌局记录。

用法：python3 -I etax/poker/check.py <牌局台产物目录…>（目录里要有 decisions.tsv 和 *.pdb）
"""
import sqlite3,sys,glob
R='23456789TJQKA'; S='♦♥♠♣'
def card(c): return None if c is None or c<0 else R[c%13]+S[c//13]
tot=bad=0
for d in sys.argv[1:]:
    p=glob.glob(d+'/*.pdb')
    if not p: print(d,'no pdb'); continue
    db=sqlite3.connect('file:'+p[0]+'?mode=ro',uri=True)
    tabs=[r[0] for r in db.execute("select name from sqlite_master where type='table'")]
    hands=list(db.execute("select UniqueGameID,HandID,Seat_1_Card_1,Seat_1_Card_2,BoardCard_1,BoardCard_2,BoardCard_3,BoardCard_4,BoardCard_5 from Hand order by UniqueGameID,HandID"))
    rows=[l.rstrip('\n').split('\t') for l in open(d+'/decisions.tsv',encoding='utf8')][1:]
    i=0; b=0
    for r in rows:
        hole=set(r[2].split()); board=set(r[3].split())
        j=i
        while j<len(hands) and {card(hands[j][2]),card(hands[j][3])}!=hole: j+=1
        if j==len(hands):
            # 时间到时正打着的最后一手，游戏还没来得及记：单独说明，不算认错。
            if all(set(x[2].split())==hole for x in rows[rows.index(r):]): print('  last hand not logged, look at the picture',r[:4]); continue
            b+=1; print('  hole not found',r[:4]); continue
        i=j; full={card(c) for c in hands[j][4:]}
        # 没摊到底的牌局记录里只有翻开的那几张
        if not board<=full: b+=1; print('  board differs',r[:4],full)
    tot+=len(rows); bad+=b
    print(d,len(hands),'hands',len(rows),'decisions',b,'wrong')
    for t in tabs:
        if t.lower()=='game': print('   ',[c[1] for c in db.execute('pragma table_info(Game)')], list(db.execute('select * from Game')))
print('total',tot,'wrong',bad)
