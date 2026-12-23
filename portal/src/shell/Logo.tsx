import styles from './Shell.module.css';

export function Logo() {
  return (
    <div className={styles.logo}>
      <img src={`${import.meta.env.BASE_URL}icon.svg`} width="28" height="28" alt="" />
      <div>
        <div className={styles.name}>Agentic Factory</div>
        <div className={styles.sub}>Portal</div>
      </div>
    </div>
  );
}
