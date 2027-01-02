import React,{useEffect,useState} from 'react';
import {View, Platform, Share} from 'react-native';
import {Text,useTheme} from './ui';
import {Button,s,spread,} from './ui';
import {request} from './api';
import {monthNow} from './month';

import {summary,period,reportText} from './reportText';

export default function MonthlyReport({token,currency,hidden,run,busy,close,backLabel='Back to dashboard'}){
  const {s,ink,muted,cream,green,serif,row,spread,palette,onCard,mode:appearanceMode}=useTheme();
  const [selected,setSelected]=useState(monthNow);
  const [report,setReport]=useState(null);
  async function load(next){
    const data=await request('analytics/report?year='+Math.floor(next/12)+'&month='+(next%12+1),token);
    setReport(data);setSelected(next);
  }
  useEffect(()=>{run(()=>load(selected));},[]);
  async function exportReport(){
    if(hidden || !report) return;
    const message=reportText(report,currency);
    if(Platform.OS!=='web'){await Share.share({message});return;}
    const url=URL.createObjectURL(new Blob([message],{type:'text/plain;charset=utf-8'}));
    const a=document.createElement('a');a.href=url;a.download='Dhan-Folio-'+period(report.year,report.month)+'.txt';
    document.body.appendChild(a);a.click();a.remove();setTimeout(()=>URL.revokeObjectURL(url),1000);
  }
  const money=value=>hidden?'••••':currency+' '+value;
  const action=(label,go,disabled=false)=><Button label={label} style={s.link} disabled={busy||disabled} onPress={go}><Text style={s.linkText}>{label}</Text></Button>;
  return <View>{action(backLabel,close)}
    <Text style={s.heading}>Monthly report</Text>
    <View style={spread}>{action('Previous month',()=>run(()=>load(selected-1)),selected<=24000)}
      <Text style={s.title}>{period(Math.floor(selected/12),selected%12+1)}</Text>
      {action('Next month',()=>run(()=>load(selected+1)),selected>=2100*12+11)}</View>
    {action(report?'Refresh report':'Load report',()=>run(()=>load(selected)))}
    {report && <>
      <Text style={s.section}>Cash flow</Text>
      {summary.map(([label,key])=><View key={key} style={[s.item,spread]}><Text style={s.title}>{label}</Text><Text>{money(report[key])}</Text></View>)}
      <Text style={s.field}>Savings rate · {hidden?'••••':report.savingsRate===null?'Unavailable (no income)':report.savingsRate+'%'}</Text>
      {report.reimbursements && <>
        <Text style={s.section}>Matched group repayments</Text>
        <Text style={s.muted}>These are already included in cash income or spending above. Matching an existing entry never moves money again. A payment to a friend is excluded from your personal cost because the bill already records your share.</Text>
        {[['Received','received'],['Paid','paid']].map(([label,key])=><View key={key} style={[s.item,spread]}><Text style={s.title}>{label}</Text><Text>{money(report.reimbursements[key])}</Text></View>)}
        {report.reimbursements.receivedByCategory && <>
          <Text style={s.muted}>Cash-month repayment categories are informational. A group is categorized only when all its active bills share one category. These amounts are already in cash flow and do not add to category budgets or personal cost.</Text>
          {[['Received by category','receivedByCategory'],['Paid by category','paidByCategory']].map(([label,key])=><View key={key}>
            <Text style={s.field}>{label}</Text>
            {report.reimbursements[key].map((item,index)=><View key={key+index} style={[s.item,spread]}><Text style={s.title}>{item.name}</Text><Text>{money(item.amount)}</Text></View>)}
          </View>)}
          {[['Received · unallocated','unallocatedReceived'],['Paid · unallocated','unallocatedPaid']].map(([label,key])=><View key={key} style={[s.item,spread]}><Text style={s.title}>{label}</Text><Text>{money(report.reimbursements[key])}</Text></View>)}
        </>}
      </>}
      {report.loanInterest && <>
        <Text style={s.section}>Recorded loan interest</Text>
        <Text style={s.muted}>Net recorded interest, including any reversals this month. Received interest is in income; paid interest is in spending. Principal movements remain separate.</Text>
        {[['Received','received'],['Paid','paid']].map(([label,key])=><View key={'interest-'+key} style={[s.item,spread]}><Text style={s.title}>{label}</Text><Text>{money(report.loanInterest[key])}</Text></View>)}
      </>}
      {report.personalCost && <>
        <Text style={s.section}>Your share · purchase month</Text>
        <Text style={s.muted}>Shared costs use your split. Refunds follow the original purchase month. Settlements clear debts and do not add spending.</Text>
        {[['Gross personal cost','gross'],['Purchase refunds allocated to you','purchasePeriodRefunds'],['Net personal cost','net']].map(([label,key])=><View key={key} style={[s.item,spread]}><Text style={s.title}>{label}</Text><Text>{money(report.personalCost[key])}</Text></View>)}
      </>}
      {[['Net spending by category',report.categories],['Net spending by merchant',report.merchants]].map(([title,rows])=><View key={title}>
        <Text style={s.section}>{title}</Text>
        {!rows.length && <Text style={s.muted}>No expenses or refunds this month.</Text>}
        {rows.map((r,i)=><View key={i} style={[s.item,spread]}><Text style={[s.title,{flex:1}]}>{r.name}</Text><Text>{money(r.amount)}</Text></View>)}
      </View>)}
      <Text style={s.section}>Monthly trend</Text>
      {report.trend.map(t=><View key={period(t.year,t.month)} style={s.item}><Text style={s.title}>{period(t.year,t.month)}</Text>
        <Text>Income {money(t.income)} · Net spending {money(t.netSpending)}</Text></View>)}
      {hidden?<Text style={s.muted}>Show amounts on the dashboard to export this report.</Text>:
        action(Platform.OS==='web'?'Download report':'Share report',()=>run(exportReport))}
    </>}
  </View>;
}
