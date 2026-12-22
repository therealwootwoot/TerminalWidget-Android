# Writes the shared engine test vectors by running the desktop's own functions.
# Usage: pwsh tools/engine-contract.ps1 -Desktop <TerminalWidget checkout> [-Out <file>]
# Only pure calculations are loaded. No account data, network, broker or order access.
param([Parameter(Mandatory)][string]$Desktop,
    [string]$Out = (Join-Path $PSScriptRoot '../core/src/test/resources/engine-contract-v1.json'))
$ErrorActionPreference = 'Stop'
[Threading.Thread]::CurrentThread.CurrentCulture = [Globalization.CultureInfo]::InvariantCulture
. (Join-Path $Desktop 'core/45-Paper.ps1')

$model = foreach ($c in @(100,100,0.3,30),@(100,110,0.25,90),@(431.25,400,0.62,7),@(18.4,20,1.1,365),@(5200,5000,0.14,1)) {
    foreach ($put in $false,$true) {
        $r = Get-ModelLeg $c[0] $c[1] $c[2] $c[3] $put
        [ordered]@{spot=$c[0];strike=$c[1];iv=$c[2];days=$c[3];put=$put
            price=$r.Price;delta=$r.Delta;gamma=$r.Gamma;vega=$r.Vega;theta=$r.Theta}
    }
}
$execution = foreach ($c in @('BUY',10,100,1000,0.1,0.02,0),@('SELL',10,100,4.56789,0.1,0,0),@('BUY',10,100,1000,1,0,100.5),
    @('SHORT',3,51.337,1000,0.05,0.1,0),@('COVER',3,51.337,1000,0.05,0.1,60),@('BUY',0.00001,100,10,0,0,0),@('HOLD',1,1,1,0,0,0),@('SELL',1,-5,1,0,0,0)) {
    $i = New-PaperInstrument 'DEMO' 'Equity' 'USD'
    $r = Get-PaperExecution $i $c[0] $c[1] $c[2] $c[3] $c[4] $c[5] $c[6]
    [ordered]@{side=$c[0];qty=$c[1];reference=$c[2];capacity=$c[3];slipPct=$c[4];spreadPct=$c[5];limit=$c[6]
        ok=$r.Ok;fillQty=$r.Qty;fillPrice=$r.Price}
}
$fee = foreach ($c in @(1000,1,0.05,0,0,1),@(50000,1,0.05,0.5,0.01,2),@(0,3,1,0,0,1)) {
    [ordered]@{value=$c[0];feeMin=$c[1];feePct=$c[2];fixedFee=$c[3];transactionPct=$c[4];multiplier=$c[5]
        fee=(Get-PaperFee $c[0] ([pscustomobject]@{FeeMin=$c[1];FeePct=$c[2];FixedFee=$c[3];TransactionPct=$c[4]}) $c[5])}
}
$long = [pscustomobject]@{Symbol='AAA';Shares=10.0;Avg=90.0}
$short = [pscustomobject]@{Symbol='BBB';Shares=-4.0;Avg=50.0}
$books = @(
    [pscustomobject]@{Start=10000.0;Cash=9100.0;Positions=@($long);Fills=@([pscustomobject]@{Fee=1.5},[pscustomobject]@{Fee=2.0});Financing=0.0}
    [pscustomobject]@{Start=10000.0;Cash=9300.0;Positions=@($long,$short);Fills=@();TotalFees=7.25;Financing=1.5}
    [pscustomobject]@{Start=500.0;Cash=500.0;Positions=@();Fills=@()}
)
$prices = @(@{AAA=101.5},@{AAA=88.0;BBB=61.0},@{},@{BBB=40.0})
$balance = foreach ($n in @(0,0),@(1,1),@(2,2),@(1,3)) {
    $b = $books[$n[0]]; $p = $prices[$n[1]]
    $r = Get-PaperBalance $b $p
    [ordered]@{book=$b;prices=$p;equity=$r.Equity;gross=$r.GrossExposure;net=$r.NetExposure;collateral=$r.Collateral
        available=$r.Available;marginViolation=$r.MarginViolation;missing=@($r.Missing);fees=$r.Fees
        realized=$r.Realized;unrealized=$r.Unrealized;netPnl=$r.NetPnl}
}
$age = foreach ($c in @(10.0,1000,1100,300,$true),@(10.0,1000,1500,300,$true),@(10.0,2000,1500,300,$true),@(0.0,1000,1100,300,$true),@(10.0,1000,1100,300,$false)) {
    [ordered]@{price=$c[0];asOf=$c[1];now=$c[2];maxAge=$c[3];tradable=$c[4];error=(Get-PaperQuoteError $c[0] $c[1] $c[2] $c[3] $c[4])}
}
$doc = [ordered]@{contract='terminalwidget-engine';version=1;source='core/45-Paper.ps1'
    desktopVersion=(Get-Content -Raw (Join-Path $Desktop 'version.json') | ConvertFrom-Json).version
    optionModel=@($model);execution=@($execution);fee=@($fee);balance=@($balance);quoteError=@($age)}
[IO.File]::WriteAllText($Out,(ConvertTo-Json $doc -Depth 8)+"`n")
