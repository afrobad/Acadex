import { useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { Mail, Lock, Eye, EyeOff, ArrowRight } from 'lucide-react';

import { useAuth } from '../../context/AuthContext';

export default function LoginForm() {
    const { signIn } = useAuth();
    const navigate = useNavigate();
    const [email, setEmail] = useState('');
    const [password, setPassword] = useState('');
    const [showPassword, setShowPassword] = useState(false);
    const [busy, setBusy] = useState(false);
    const [error, setError] = useState('');

    async function submit(event) {
        event.preventDefault();
        setError('');
        setBusy(true);

        try {
            await signIn({ email: email.trim(), password });
            navigate('/dashboard');
        } catch (loginError) {
            setError(loginError.message || 'Login failed');
        } finally {
            setBusy(false);
        }
    }

    return (
        <form className="login-form" onSubmit={submit}>
            <label>
                University email
                <div className="input">
                    <Mail />
                    <input
                        name="email"
                        type="email"
                        placeholder="name@diu.edu.bd"
                        value={email}
                        onChange={(event) => setEmail(event.target.value)}
                        required
                    />
                </div>
            </label>

            <label>
                Password
                <div className="input">
                    <Lock />
                    <input
                        name="password"
                        type={showPassword ? 'text' : 'password'}
                        placeholder="Enter password"
                        value={password}
                        onChange={(event) => setPassword(event.target.value)}
                        required
                    />
                    <button
                        type="button"
                        className="eye"
                        aria-label={showPassword ? 'Hide password' : 'Show password'}
                        onClick={() => setShowPassword((visible) => !visible)}
                    >
                        {showPassword ? <EyeOff /> : <Eye />}
                    </button>
                </div>
            </label>

            {error && <p className="error">{error}</p>}

            <button className="primary" disabled={busy}>
                {busy ? 'Signing in...' : 'Sign in to Acadex'} <ArrowRight size={17} />
            </button>
            <small>Authorized faculty and academic mentors only.</small>
        </form>
    );
}
