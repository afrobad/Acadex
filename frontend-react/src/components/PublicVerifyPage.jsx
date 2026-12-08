import React, { useEffect, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { CheckCircle2, Search, ShieldCheck, XCircle } from 'lucide-react';
import { api } from '../api/client';

export default function PublicVerifyPage() {
  const { code: routeCode } = useParams();
  const [code, setCode] = useState(routeCode || 'REC-DIU-2026-041');
  const [result, setResult] = useState(null);
  const [loading, setLoading] = useState(false);

  const lookup = async (targetCode) => {
    if (!targetCode?.trim()) return;
    setLoading(true);
    try {
      const res = await api.verifyRecommendation(targetCode.trim());
      setResult({ ok: true, data: res });
    } catch (err) {
      setResult({ ok: false, message: err.message });
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    if (routeCode) lookup(routeCode);
  }, [routeCode]);

  return (
    <div className="min-h-screen bg-[#0b2926] flex items-center justify-center p-4">
      <div className="bg-white rounded-2xl shadow-2xl border border-slate-200 w-full max-w-lg p-7 space-y-5">
        <div className="flex items-center gap-3">
          <div className="w-10 h-10 rounded-xl bg-emerald-50 border border-emerald-200 flex items-center justify-center">
            <ShieldCheck className="w-5 h-5 text-emerald-700" />
          </div>
          <div>
            <h1 className="text-lg font-bold text-slate-900">DIU Recommendation Verifier</h1>
            <p className="text-xs text-slate-500">Public authenticity check for `REC-DIU-*` verification codes</p>
          </div>
        </div>

        <form
          onSubmit={(e) => {
            e.preventDefault();
            lookup(code);
          }}
          className="flex gap-2"
        >
          <div className="relative flex-1">
            <Search className="w-4 h-4 text-slate-400 absolute left-3 top-2.5" />
            <input
              value={code}
              onChange={(e) => setCode(e.target.value)}
              placeholder="REC-DIU-2026-041"
              className="w-full pl-9 pr-3 py-2 text-sm font-mono rounded-xl border border-slate-200"
            />
          </div>
          <button type="submit" disabled={loading} className="px-4 py-2 rounded-xl bg-[#0b2926] text-white text-xs font-semibold">
            {loading ? 'Checking...' : 'Verify'}
          </button>
        </form>

        {result && (
          <div className={`p-4 rounded-xl border text-xs space-y-1.5 ${result.ok ? 'bg-emerald-50 border-emerald-200 text-emerald-950' : 'bg-rose-50 border-rose-200 text-rose-900'}`}>
            {result.ok ? (
              <>
                <div className="flex items-center gap-1.5 font-bold text-sm">
                  <CheckCircle2 className="w-4 h-4 text-emerald-600" />
                  Verified Authentic Document ({result.data.verificationCode})
                </div>
                <div><strong>Student:</strong> {result.data.studentName} ({result.data.studentRegId})</div>
                <div><strong>Target:</strong> {result.data.programName} at {result.data.recipientInstitution}</div>
                <div><strong>Issued By:</strong> {result.data.issuedBy} • {result.data.department}</div>
                <div><strong>Status:</strong> {result.data.status}</div>
              </>
            ) : (
              <div className="flex items-center gap-1.5 font-bold">
                <XCircle className="w-4 h-4 text-rose-600" />
                {result.message}
              </div>
            )}
          </div>
        )}

        <div className="pt-2 border-t border-slate-100 text-xs text-center">
          <Link to="/login" className="font-semibold text-emerald-700 hover:text-emerald-900">
            ← Back to Acadex Sign In
          </Link>
        </div>
      </div>
    </div>
  );
}
