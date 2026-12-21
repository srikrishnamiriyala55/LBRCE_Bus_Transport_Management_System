import { ArrowDown, ArrowRight, ArrowUpRight, BusFront, ChevronDown, Clock3, GraduationCap, MapPin, Phone, Search, X } from 'lucide-react';
import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import busPhoto from '../assets/transport/bus.webp';
import campusAerial from '../assets/transport/campus-aerial.jpg';
import campusPathPhoto from '../assets/transport/campus-path.webp';
import campusPhoto from '../assets/transport/campus.webp';
import fleetPhoto from '../assets/transport/fleet.webp';
import catalog from '../data/collegeTransportCatalog.json';
import './home.css';

const collegeName = 'Lakireddy Bali Reddy College of Engineering';
const collegeMapEmbed = 'https://www.google.com/maps/embed?pb=%211m18%211m12%211m3%211d3820.5542887914007%212d80.63260511434504%213d16.74907662530932%212m3%211f0%212f0%213f0%213m2%211i1024%212i768%214f13.1%213m3%211m2%211s0x3a35dcd4e3536a51%3A0x2c2b18ea19cc6cfb%212sLakireddy+Bali+Reddy+College+of+Engineering%215e0%213m2%211sen%212sin%214v1627914001821%215m2%211sen%212sin';
const collegeMapLink = 'https://www.google.com/maps/search/?api=1&query=16.749072%2C80.634794';
const featuredRoutes = new Set(['S1', 'S2', 'S3']);
const formatPlace = (name) => name.toLowerCase()
  .replace(/\b[a-z]/g, letter => letter.toUpperCase())
  .replace(/\b(Rtc|Esi|Sbi|Ntr|Srr)\b/g, abbreviation => abbreviation.toUpperCase());

const routes = catalog.routes.filter(route => route.stops.length).map(route => ({
  ...route,
  searchText: [route.code, route.title, ...route.stops.map(stop => stop.name)].join(' ').toLowerCase(),
}));

function RouteCard({ route }) {
  const firstStop = route.stops[0];
  const origin = formatPlace(firstStop.name);

  return (
    <details className="transport-route">
      <summary>
        <span className="transport-route-top">
          <span className="transport-route-code"><BusFront size={17} aria-hidden="true" /> {route.code}</span>
          <span className="transport-stop-count">{route.stops.length} stops</span>
        </span>
        <span className="transport-route-origin">{origin}</span>
        <span className="transport-route-destination"><ArrowRight size={15} aria-hidden="true" /> LBRCE, Mylavaram</span>
        <span className="transport-route-toggle">Boarding points <ChevronDown size={17} aria-hidden="true" /></span>
      </summary>
      <table aria-label={`${route.code} boarding points and pickup times`}>
        <thead><tr><th scope="col">Boarding point</th><th scope="col">Pickup</th></tr></thead>
        <tbody>
          {route.stops.map((stop, index) => (
            <tr key={`${index}-${stop.name}`}>
              <td>{formatPlace(stop.name)}</td>
              <td>{stop.time || '—'}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </details>
  );
}

export default function Home() {
  const [search, setSearch] = useState('');
  const [showAll, setShowAll] = useState(false);
  const query = search.trim().toLowerCase();
  const exactRoute = query ? routes.find(route => route.code.toLowerCase() === query) : undefined;
  const matches = exactRoute ? [exactRoute] : routes.filter(route => route.searchText.includes(query));
  const visibleRoutes = query || showAll ? matches : matches.filter(route => featuredRoutes.has(route.code));

  useEffect(() => {
    const target = window.location.hash.slice(1);
    if (target) document.getElementById(target)?.scrollIntoView();
    else window.scrollTo(0, 0);
  }, []);

  return (
    <div className="transport-home" id="home">
      <a className="transport-skip" href="#main-content">Skip to content</a>
      <header className="transport-header">
        <div className="transport-container transport-header-inner">
          <a href="#home" className="transport-wordmark">
            <img src="/logo.jpg" alt="" width="44" height="44" />
            <span><strong>LBRCE</strong><small>College Transport</small></span>
          </a>
          <nav className="transport-nav" aria-label="Homepage">
            <a href="#routes">Bus Routes</a>
            <a href="#campus">Campus</a>
            <a href="#contact">Contact</a>
          </nav>
          <nav className="transport-auth" aria-label="Account">
            <Link className="transport-button transport-button-outline" to="/login">Login</Link>
            <Link className="transport-button transport-button-dark" to="/signup">Sign Up <ArrowUpRight size={15} aria-hidden="true" /></Link>
          </nav>
        </div>
      </header>

      <main id="main-content">
        <section className="transport-container transport-intro" aria-labelledby="transport-title">
          <div className="transport-hero">
            <figure className="transport-hero-photo">
              <img src={campusAerial} alt="Aerial view of the LBRCE campus in Mylavaram" fetchpriority="high" width="1499" height="547" />
              <figcaption>
                <a href="#campus-location"><MapPin size={17} aria-hidden="true" /> Mylavaram, Andhra Pradesh</a>
              </figcaption>
            </figure>
            <div className="transport-hero-content">
              <p className="transport-eyebrow"><GraduationCap size={19} aria-hidden="true" /> LBRCE College Transport</p>
              <h1 id="transport-title">Your ride to <em>campus starts here.</em></h1>
              <p className="transport-hero-description">Find your bus and boarding point, then sign in to apply for transport, check your fees, or view your bus pass.</p>
              <div className="transport-hero-actions">
                <a className="transport-button transport-button-primary" href="#routes">Explore bus routes <ArrowDown size={18} aria-hidden="true" /></a>
                <a className="transport-button transport-button-hero-outline" href="#campus">See campus</a>
              </div>
            </div>
          </div>

          <div className="transport-quick-links">
            <a href="#routes"><BusFront aria-hidden="true" /><span><strong>{routes.length} published routes</strong><small>Find your bus by route or stop</small></span></a>
            <a href="#routes"><Clock3 aria-hidden="true" /><span><strong>Morning pickup times</strong><small>Check your stop before you leave</small></span></a>
            <Link to="/login"><ArrowUpRight aria-hidden="true" /><span><strong>Transport portal</strong><small>Applications, fees and bus passes</small></span></Link>
          </div>
        </section>

        <section className="transport-container transport-routes" id="routes" aria-labelledby="transport-routes-title">
          <div className="transport-section-head">
            <div>
              <p className="transport-eyebrow"><span /> Bus routes</p>
              <h2 id="transport-routes-title">Find your ride.</h2>
              <p>Search for a bus number or a boarding point. Open a route to see its published pickup times.</p>
            </div>
            <div className="transport-search">
              <label className="sr-only" htmlFor="transport-route-search">Search by bus route or boarding point</label>
              <Search size={19} aria-hidden="true" />
              <input id="transport-route-search" type="search" placeholder="Type S1 or Nidamanuru" value={search} onChange={event => setSearch(event.target.value)} />
              {search && <button type="button" aria-label="Clear route search" onClick={() => setSearch('')}><X size={17} aria-hidden="true" /></button>}
            </div>
          </div>
          {query && <p className="transport-results" role="status">{matches.length} {matches.length === 1 ? 'route' : 'routes'} found</p>}
          {visibleRoutes.length ? (
            <div className="transport-route-grid">{visibleRoutes.map(route => <RouteCard key={route.code} route={route} />)}</div>
          ) : <p className="transport-no-results">No routes match that search. Try a nearby boarding point or route code.</p>}
          {!query && (
            <button className="transport-button transport-button-outline transport-route-footer" type="button" onClick={() => setShowAll(value => !value)}>
              {showAll ? 'Show featured routes' : 'View all routes'} <ChevronDown size={17} aria-hidden="true" className={showAll ? 'transport-chevron-up' : ''} />
            </button>
          )}
        </section>

        <section className="transport-campus" id="campus" aria-labelledby="transport-campus-title">
          <div className="transport-container">
            <div className="transport-section-head">
              <div>
                <p className="transport-eyebrow"><span /> Campus &amp; fleet</p>
                <h2 id="transport-campus-title">Good days start with a good ride.</h2>
                <p>From your neighbourhood stop to the LBRCE campus in Mylavaram.</p>
              </div>
            </div>
            <div className="transport-gallery">
              <figure className="transport-gallery-main">
                <img src={campusPhoto} alt="The LBRCE academic blocks and tree-lined campus approach" loading="lazy" decoding="async" />
                <figcaption>LBRCE campus</figcaption>
              </figure>
              <figure className="transport-gallery-academic">
                <img src={campusPathPhoto} alt="Walkway alongside an LBRCE academic building" loading="lazy" decoding="async" />
                <figcaption>Academic buildings</figcaption>
              </figure>
              <figure>
                <img src={busPhoto} alt="Yellow LBRCE college bus with another bus behind it" loading="lazy" decoding="async" />
                <figcaption>College bus</figcaption>
              </figure>
              <figure>
                <img src={fleetPhoto} alt="Original college photographs of LBRCE’s yellow bus fleet" loading="lazy" decoding="async" />
                <figcaption>College fleet</figcaption>
              </figure>
            </div>
          </div>
        </section>
      </main>

      <footer className="transport-footer" id="contact">
        <div className="transport-container">
          <div className="transport-footer-grid">
            <div className="transport-footer-brand">
              <img src="/logo.jpg" alt="" width="52" height="52" />
              <div><strong>{collegeName}</strong><p>College Bus Transportation</p></div>
            </div>
            <div>
              <h2>Explore</h2>
              <a href="#routes">Bus routes</a>
              <Link to="/login">Login</Link>
              <Link to="/signup">Student sign up</Link>
            </div>
            <div>
              <h2>College contact</h2>
              <address>L.B. Reddy Nagar, Mylavaram 521230<br />Andhra Pradesh, India</address>
              <a href="tel:+918659222933"><Phone size={15} aria-hidden="true" /> 08659 222933</a>
            </div>
          </div>
          <section className="transport-location" id="campus-location" aria-labelledby="campus-location-title" tabIndex={-1}>
            <div className="transport-location-head">
              <h2 id="campus-location-title">College location</h2>
              <a href={collegeMapLink} target="_blank" rel="noopener noreferrer">
                Open in Google Maps <ArrowUpRight size={16} aria-hidden="true" />
              </a>
            </div>
            <iframe
              src={collegeMapEmbed}
              title={`Google Maps location of ${collegeName}`}
              loading="lazy"
              referrerPolicy="strict-origin-when-cross-origin"
            />
          </section>
          <div className="transport-footer-bottom">
            <span>© {new Date().getFullYear()} LBRCE College Transport</span>
            <a href="#home">Back to top ↑</a>
          </div>
        </div>
      </footer>
    </div>
  );
}
