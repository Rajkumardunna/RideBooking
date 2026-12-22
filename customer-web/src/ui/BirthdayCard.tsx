import { Link } from 'react-router-dom';
import { useAuth } from '../lib/auth';
import { useAsync } from './components';

interface BirthdayOffer { state: 'NONE' | 'ADD_DOB' | 'ACTIVE'; title?: string | null; text?: string | null }

/**
 * Home page card for signed-in customers while the birthday offer is on: happy birthday (offer can be used now) or
 * "add your date of birth". The server decides which one; the words come from Admin > Settings, category BIRTHDAY.
 */
export function BirthdayCard() {
  const { api, user } = useAuth();
  const offer = useAsync(() => (user ? api.get<BirthdayOffer>('/api/bus/birthday-offer').catch(() => null) : Promise.resolve(null)), [user?.id, user?.dateOfBirth]);
  const o = offer.data;
  if (!user || !o?.title) return null;
  const body = (
    <>
      <span className="promote-icon" aria-hidden="true">{o.state === 'ACTIVE' ? '🎂' : '🎁'}</span>
      <span><b>{o.title}</b>{o.text && <span className="muted small" style={{ display: 'block' }}>{o.text}</span>}</span>
    </>
  );
  return o.state === 'ADD_DOB'
    ? <Link to="/account" className="promote-card birthday-card">{body}<span className="btn btn-primary">Add date of birth</span></Link>
    : <div className="promote-card birthday-card" role="status">{body}</div>;
}
